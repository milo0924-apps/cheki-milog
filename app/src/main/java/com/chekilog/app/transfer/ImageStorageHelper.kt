package com.chekilog.app.transfer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

object ImageStorageHelper {

    fun imagesDir(context: Context): File {
        val dir = File(context.filesDir, "images")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    suspend fun importImageFromUri(context: Context, uri: Uri, maxDimension: Int = 1280): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                // First decode bounds
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
                val w = boundsOpts.outWidth
                val h = boundsOpts.outHeight
                if (w <= 0 || h <= 0) return@runCatching null

                var sampleSize = 1
                while (w / sampleSize > maxDimension * 2 || h / sampleSize > maxDimension * 2) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val decoded = resolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, decodeOpts)
                } ?: return@runCatching null

                val finalBitmap = if (decoded.width > maxDimension || decoded.height > maxDimension) {
                    val scale = maxDimension.toFloat() / maxOf(decoded.width, decoded.height).toFloat()
                    val nw = (decoded.width * scale).toInt().coerceAtLeast(1)
                    val nh = (decoded.height * scale).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(decoded, nw, nh, true).also {
                        if (it != decoded) decoded.recycle()
                    }
                } else {
                    decoded
                }

                val outFile = File(imagesDir(context), "${UUID.randomUUID()}.jpg")
                FileOutputStream(outFile).use { fos ->
                    finalBitmap.compress(Bitmap.CompressFormat.JPEG, 88, fos)
                }
                finalBitmap.recycle()
                outFile.absolutePath
            }.getOrNull()
        }
}
