package com.chekilog.app.sync

import android.content.Context
import android.net.Uri
import com.chekilog.app.data.AppPreferences
import com.chekilog.app.data.ChekiDao
import com.chekilog.app.transfer.BackupManager
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

data class CloudSyncMeta(
    val version: Int,
    val updatedAt: Long,
    val recordCount: Int,
    val memberCount: Int,
    val device: String
)

object GoogleDriveSyncManager {

    const val DRIVE_APPDATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    private const val META_FILENAME = "cheki_milog_sync_meta.json"
    private const val BACKUP_FILENAME = "cheki_milog_cloud_sync.zip"

    fun buildSignInClient(context: Context): GoogleSignInClient {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(DRIVE_APPDATA_SCOPE))
            .build()
        return GoogleSignIn.getClient(context, gso)
    }

    fun getSignedInAccount(context: Context): GoogleSignInAccount? {
        val acct = GoogleSignIn.getLastSignedInAccount(context) ?: return null
        return if (GoogleSignIn.hasPermissions(acct, Scope(DRIVE_APPDATA_SCOPE))) acct else null
    }

    suspend fun fetchAccessToken(context: Context, account: GoogleSignInAccount): String =
        withContext(Dispatchers.IO) {
            val androidAccount = account.account
                ?: throw IllegalStateException("找不到有效的 Google 帳號授權，請重新登入")
            GoogleAuthUtil.getToken(context, androidAccount, "oauth2:$DRIVE_APPDATA_SCOPE")
        }

    suspend fun invalidateToken(context: Context, token: String) = withContext(Dispatchers.IO) {
        runCatching { GoogleAuthUtil.clearToken(context, token) }
    }

    private fun findAppDataFileId(token: String, filename: String): String? {
        val query = URLEncoder.encode(
            "name='$filename' and 'appDataFolder' in parents and trashed=false",
            "UTF-8"
        )
        val url = URL("https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=$query&fields=files(id,name)&pageSize=1")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Google Drive 查詢失敗 (HTTP $code)")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val files = JSONObject(body).optJSONArray("files") ?: return null
            return if (files.length() > 0) files.getJSONObject(0).optString("id", "").takeIf { it.isNotBlank() } else null
        } finally {
            conn.disconnect()
        }
    }

    private fun uploadAppDataBytes(
        token: String,
        filename: String,
        mimeType: String,
        dataFile: File
    ) {
        val existingId = findAppDataFileId(token, filename)
        if (existingId != null) {
            val url = URL("https://www.googleapis.com/upload/drive/v3/files/$existingId?uploadType=media")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "PATCH"
                doOutput = true
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", mimeType)
            }
            try {
                FileInputStream(dataFile).use { fis ->
                    conn.outputStream.use { os -> fis.copyTo(os) }
                }
                if (conn.responseCode !in 200..299) {
                    throw IllegalStateException("Google Drive 更新失敗 (HTTP ${conn.responseCode})")
                }
            } finally {
                conn.disconnect()
            }
            return
        }

        // Multipart upload to create inside appDataFolder
        val boundary = "ChekiMiLogBoundary_${UUID.randomUUID()}"
        val url = URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
        }
        try {
            val metadataJson = JSONObject().apply {
                put("name", filename)
                put("parents", org.json.JSONArray().put("appDataFolder"))
            }.toString()

            DataOutputStream(conn.outputStream).use { out ->
                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Type: application/json; charset=UTF-8\r\n\r\n")
                out.write(metadataJson.toByteArray(Charsets.UTF_8))
                out.writeBytes("\r\n--$boundary\r\n")
                out.writeBytes("Content-Type: $mimeType\r\n\r\n")
                FileInputStream(dataFile).use { fis -> fis.copyTo(out) }
                out.writeBytes("\r\n--$boundary--\r\n")
                out.flush()
            }
            if (conn.responseCode !in 200..299) {
                throw IllegalStateException("Google Drive 上傳失敗 (HTTP ${conn.responseCode})")
            }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun fetchCloudMeta(token: String): CloudSyncMeta? = withContext(Dispatchers.IO) {
        val fileId = findAppDataFileId(token, META_FILENAME) ?: return@withContext null
        val url = URL("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            if (conn.responseCode !in 200..299) return@withContext null
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            CloudSyncMeta(
                version = json.optInt("version", 2),
                updatedAt = json.optLong("updatedAt", 0L),
                recordCount = json.optInt("recordCount", 0),
                memberCount = json.optInt("memberCount", 0),
                device = json.optString("device", "Unknown")
            )
        } finally {
            conn.disconnect()
        }
    }

    suspend fun uploadCloudSnapshot(
        context: Context,
        dao: ChekiDao,
        prefs: AppPreferences,
        token: String,
        updatedAt: Long = System.currentTimeMillis()
    ): CloudSyncMeta = withContext(Dispatchers.IO) {
        val zipFile = BackupManager.exportChekiLogBackup(context, dao, prefs)
        val recordCount = dao.getAllRecords().size
        val memberCount = dao.getAllMembers().size
        val meta = CloudSyncMeta(
            version = 2,
            updatedAt = updatedAt,
            recordCount = recordCount,
            memberCount = memberCount,
            device = "Android"
        )
        val metaFile = File(context.cacheDir, "sync_meta_${System.currentTimeMillis()}.json")
        try {
            metaFile.writeText(
                JSONObject().apply {
                    put("version", meta.version)
                    put("updatedAt", meta.updatedAt)
                    put("recordCount", meta.recordCount)
                    put("memberCount", meta.memberCount)
                    put("device", meta.device)
                }.toString(),
                Charsets.UTF_8
            )
            uploadAppDataBytes(token, BACKUP_FILENAME, "application/zip", zipFile)
            uploadAppDataBytes(token, META_FILENAME, "application/json", metaFile)
            meta
        } finally {
            metaFile.delete()
            zipFile.delete()
        }
    }

    suspend fun downloadCloudSnapshot(
        context: Context,
        dao: ChekiDao,
        prefs: AppPreferences,
        token: String,
        replaceExisting: Boolean
    ): CloudSyncMeta? = withContext(Dispatchers.IO) {
        val fileId = findAppDataFileId(token, BACKUP_FILENAME)
            ?: throw IllegalStateException("Google 雲端尚未建立任何同步備份")
        val tmpZip = File(context.cacheDir, "cloud_download_${System.currentTimeMillis()}.zip")
        try {
            val url = URL("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("Authorization", "Bearer $token")
            }
            try {
                if (conn.responseCode !in 200..299) {
                    throw IllegalStateException("Google 雲端下載失敗 (HTTP ${conn.responseCode})")
                }
                BufferedInputStream(conn.inputStream).use { input ->
                    FileOutputStream(tmpZip).use { output -> input.copyTo(output) }
                }
            } finally {
                conn.disconnect()
            }
            BackupManager.importBackupUri(context, Uri.fromFile(tmpZip), dao, prefs, replaceExisting)
            fetchCloudMeta(token)
        } finally {
            tmpZip.delete()
        }
    }
}
