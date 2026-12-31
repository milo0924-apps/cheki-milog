package com.chekilog.app.transfer

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.chekilog.app.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ImportSummary(
    val sourceFormat: String, // "Chekiroku" or "ChekiLog"
    val groupCount: Int,
    val memberCount: Int,
    val categoryCount: Int,
    val recordCount: Int,
    val imageCount: Int,
    val samePersonGroupCount: Int
)

object BackupManager {

    private fun extractBasename(rawPath: String?): String? {
        if (rawPath.isNullOrBlank()) return null
        val normalized = rawPath.replace('\\', '/')
        val idx = normalized.lastIndexOf('/')
        val name = if (idx >= 0) normalized.substring(idx + 1) else normalized
        return name.takeIf { it.isNotBlank() }
    }

    /**
     * Imports any supported backup format:
     * 1. Cheki miLog / ChekiLog native backup (.zip containing chekilog_backup.json + images/)
     * 2. Chekiroku backup (.chekiroku ZIP containing my.db + images/)
     * 3. Cheki miLog exported CSV (.csv)
     */
    suspend fun importBackupUri(
        context: Context,
        uri: Uri,
        dao: ChekiDao,
        prefs: AppPreferences? = null,
        replaceExisting: Boolean
    ): ImportSummary = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, "import_tmp_${System.currentTimeMillis()}")
        tempDir.mkdirs()
        val destImagesDir = ImageStorageHelper.imagesDir(context)
        val extractedImagesByName = mutableMapOf<String, String>()

        try {
            val rawFile = File(tempDir, "incoming_backup")
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                FileOutputStream(rawFile).use { fos ->
                    inputStream.copyTo(fos)
                }
            } ?: throw IllegalArgumentException("無法讀取選擇的備份檔案")

            if (rawFile.length() < 4) {
                throw IllegalArgumentException("檔案內容為空或格式無效")
            }

            val header = ByteArray(4)
            FileInputStream(rawFile).use { it.read(header) }
            val isZip = header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()

            if (!isZip) {
                // Treat as CSV backup
                return@withContext importCsvFile(
                    csvFile = rawFile,
                    dao = dao,
                    replaceExisting = replaceExisting
                )
            }

            var myDbFile: File? = null
            var chekiLogJsonFile: File? = null

            FileInputStream(rawFile).use { fis ->
                ZipInputStream(BufferedInputStream(fis)).use { zis ->
                    var entry: ZipEntry? = zis.nextEntry
                    val buffer = ByteArray(16 * 1024)
                    while (entry != null) {
                        val name = entry.name.replace('\\', '/')
                        if (!entry.isDirectory) {
                            when {
                                name == "my.db" || name.endsWith("/my.db") -> {
                                    val out = File(tempDir, "my.db")
                                    FileOutputStream(out).use { fos ->
                                        var len: Int
                                        while (zis.read(buffer).also { len = it } > 0) {
                                            fos.write(buffer, 0, len)
                                        }
                                    }
                                    myDbFile = out
                                }
                                name == "chekilog_backup.json" || name.endsWith("/chekilog_backup.json") -> {
                                    val out = File(tempDir, "chekilog_backup.json")
                                    FileOutputStream(out).use { fos ->
                                        var len: Int
                                        while (zis.read(buffer).also { len = it } > 0) {
                                            fos.write(buffer, 0, len)
                                        }
                                    }
                                    chekiLogJsonFile = out
                                }
                                name.startsWith("images/") -> {
                                    val baseName = extractBasename(name)
                                    if (baseName != null && !baseName.contains("..")) {
                                        val out = File(destImagesDir, baseName)
                                        FileOutputStream(out).use { fos ->
                                            var len: Int
                                            while (zis.read(buffer).also { len = it } > 0) {
                                                fos.write(buffer, 0, len)
                                            }
                                        }
                                        extractedImagesByName[baseName] = out.absolutePath
                                    }
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }

            when {
                chekiLogJsonFile != null -> importChekiLogJson(
                    jsonFile = chekiLogJsonFile!!,
                    imagesByName = extractedImagesByName,
                    dao = dao,
                    prefs = prefs,
                    replaceExisting = replaceExisting
                )
                myDbFile != null -> importChekirokuDb(
                    dbFile = myDbFile!!,
                    imagesByName = extractedImagesByName,
                    dao = dao,
                    replaceExisting = replaceExisting
                )
                else -> throw IllegalArgumentException("備份檔中找不到有效的紀錄資料（chekilog_backup.json 或 my.db）")
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun hasTable(db: SQLiteDatabase, table: String): Boolean {
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
            arrayOf(table)
        ).use { return it.moveToFirst() }
    }

    private fun Cursor.getStringOrNull(colName: String): String? {
        val idx = getColumnIndex(colName)
        return if (idx >= 0 && !isNull(idx)) getString(idx) else null
    }

    private fun Cursor.getIntOrDefault(colName: String, def: Int): Int {
        val idx = getColumnIndex(colName)
        return if (idx >= 0 && !isNull(idx)) getInt(idx) else def
    }

    private fun Cursor.getLongOrNull(colName: String): Long? {
        val idx = getColumnIndex(colName)
        return if (idx >= 0 && !isNull(idx)) getLong(idx) else null
    }

    private fun Cursor.getDoubleOrNull(colName: String): Double? {
        val idx = getColumnIndex(colName)
        return if (idx >= 0 && !isNull(idx)) getDouble(idx) else null
    }

    private suspend fun importChekirokuDb(
        dbFile: File,
        imagesByName: Map<String, String>,
        dao: ChekiDao,
        replaceExisting: Boolean
    ): ImportSummary {
        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            // 1. Sort orders
            val groupOrderMap = mutableMapOf<Long, Int>()
            if (hasTable(db, "group_sort_order_list")) {
                db.rawQuery("SELECT id, group_id FROM group_sort_order_list ORDER BY id ASC", null).use { c ->
                    var idx = 0
                    while (c.moveToNext()) {
                        val gid = c.getLongOrNull("group_id")
                        if (gid != null && !groupOrderMap.containsKey(gid)) {
                            groupOrderMap[gid] = idx++
                        }
                    }
                }
            }

            val categoryOrderMap = mutableMapOf<Long, Int>()
            if (hasTable(db, "category_sort_order_list")) {
                db.rawQuery("SELECT id, category_id FROM category_sort_order_list ORDER BY id ASC", null).use { c ->
                    var idx = 0
                    while (c.moveToNext()) {
                        val cid = c.getLongOrNull("category_id")
                        if (cid != null && !categoryOrderMap.containsKey(cid)) {
                            categoryOrderMap[cid] = idx++
                        }
                    }
                }
            }

            val memberOrderMap = mutableMapOf<Long, Int>()
            if (hasTable(db, "member_sort_order_list")) {
                db.rawQuery("SELECT id, member_id FROM member_sort_order_list ORDER BY id ASC", null).use { c ->
                    var idx = 0
                    while (c.moveToNext()) {
                        val mid = c.getLongOrNull("member_id")
                        if (mid != null && !memberOrderMap.containsKey(mid)) {
                            memberOrderMap[mid] = idx++
                        }
                    }
                }
            }

            val favoritesMap = mutableMapOf<Long, Int>()
            if (hasTable(db, "member_favorites")) {
                db.rawQuery("SELECT member_id, sort_order FROM member_favorites", null).use { c ->
                    while (c.moveToNext()) {
                        val mid = c.getLongOrNull("member_id") ?: continue
                        favoritesMap[mid] = c.getIntOrDefault("sort_order", 0)
                    }
                }
            }

            val hiddenSet = mutableSetOf<Long>()
            if (hasTable(db, "member_hidden_list")) {
                db.rawQuery("SELECT member_id FROM member_hidden_list", null).use { c ->
                    while (c.moveToNext()) {
                        c.getLongOrNull("member_id")?.let { hiddenSet.add(it) }
                    }
                }
            }

            val samePersonMap = mutableMapOf<Long, Pair<Int, Int>>()
            if (hasTable(db, "same_person")) {
                db.rawQuery("SELECT same_id, member_id, sort_order FROM same_person", null).use { c ->
                    while (c.moveToNext()) {
                        val mid = c.getLongOrNull("member_id") ?: continue
                        val sid = c.getIntOrDefault("same_id", 0)
                        val order = c.getIntOrDefault("sort_order", 0)
                        if (sid > 0) samePersonMap[mid] = Pair(sid, order)
                    }
                }
            }

            // 2. Groups
            val groups = mutableListOf<GroupEntity>()
            if (hasTable(db, "group_name")) {
                db.rawQuery("SELECT id, name FROM group_name", null).use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLongOrNull("id") ?: continue
                        val name = c.getStringOrNull("name")?.trim().orEmpty()
                        if (name.isNotEmpty()) {
                            groups.add(GroupEntity(id = id, name = name, sortOrder = groupOrderMap[id] ?: id.toInt()))
                        }
                    }
                }
            }

            // 3. Categories
            val categories = mutableListOf<CategoryEntity>()
            if (hasTable(db, "category_name")) {
                db.rawQuery("SELECT * FROM category_name", null).use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLongOrNull("id") ?: continue
                        val name = c.getStringOrNull("name")?.trim().orEmpty()
                        if (name.isNotEmpty()) {
                            categories.add(
                                CategoryEntity(
                                    id = id,
                                    name = name,
                                    isDefaultTallyTarget = c.getIntOrDefault("is_default_tally_target", 1) != 0,
                                    defaultUnitPrice = 0,
                                    sortOrder = categoryOrderMap[id] ?: id.toInt()
                                )
                            )
                        }
                    }
                }
            }
            if (categories.isEmpty()) {
                categories.add(CategoryEntity(id = 1, name = "拍立得", sortOrder = 0))
            }

            // 4. Events (skip empty-string placeholder rows, remember valid IDs)
            val events = mutableListOf<EventEntity>()
            val validEventIds = mutableSetOf<Long>()
            if (hasTable(db, "event_name")) {
                db.rawQuery("SELECT * FROM event_name", null).use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLongOrNull("id") ?: continue
                        val name = c.getStringOrNull("event_name")?.trim().orEmpty()
                        if (name.isNotEmpty()) {
                            val imgBase = extractBasename(c.getStringOrNull("image_path"))
                            events.add(
                                EventEntity(
                                    id = id,
                                    name = name,
                                    imagePath = imgBase?.let { imagesByName[it] },
                                    lastUsedAt = c.getLongOrNull("last_used_at") ?: System.currentTimeMillis()
                                )
                            )
                            validEventIds.add(id)
                        }
                    }
                }
            }

            // 5. Halls
            val halls = mutableListOf<HallEntity>()
            val validHallIds = mutableSetOf<Long>()
            if (hasTable(db, "hall_name")) {
                db.rawQuery("SELECT * FROM hall_name", null).use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLongOrNull("id") ?: continue
                        val name = c.getStringOrNull("hall_name")?.trim().orEmpty()
                        if (name.isNotEmpty()) {
                            halls.add(
                                HallEntity(
                                    id = id,
                                    name = name,
                                    address = c.getStringOrNull("formatted_address"),
                                    latitude = c.getDoubleOrNull("latitude"),
                                    longitude = c.getDoubleOrNull("longitude"),
                                    countryCode = c.getStringOrNull("country_code"),
                                    lastUsedAt = c.getLongOrNull("last_used_at") ?: System.currentTimeMillis()
                                )
                            )
                            validHallIds.add(id)
                        }
                    }
                }
            }

            // 6. Members
            val members = mutableListOf<MemberEntity>()
            val validGroupIds = groups.map { it.id }.toSet()
            if (hasTable(db, "member_info")) {
                db.rawQuery("SELECT * FROM member_info", null).use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLongOrNull("id") ?: continue
                        val name = c.getStringOrNull("member_name")?.trim().orEmpty().ifEmpty { "未命名成員 #$id" }
                        val gid = c.getLongOrNull("group_id")?.takeIf { it in validGroupIds }
                        val imgBase = extractBasename(c.getStringOrNull("image_path"))
                        val sp = samePersonMap[id]
                        members.add(
                            MemberEntity(
                                id = id,
                                name = name,
                                groupId = gid,
                                red = c.getIntOrDefault("red", 236).coerceIn(0, 255),
                                green = c.getIntOrDefault("green", 72).coerceIn(0, 255),
                                blue = c.getIntOrDefault("blue", 153).coerceIn(0, 255),
                                imagePath = imgBase?.let { imagesByName[it] },
                                hashtag = c.getStringOrNull("hashtag"),
                                isFavorite = favoritesMap.containsKey(id),
                                favoriteOrder = favoritesMap[id] ?: 0,
                                isHidden = hiddenSet.contains(id),
                                sortOrder = memberOrderMap[id] ?: id.toInt(),
                                samePersonId = sp?.first,
                                samePersonOrder = sp?.second ?: 0,
                                defaultUnitPrice = 0,
                                createdAt = c.getLongOrNull("created_at") ?: System.currentTimeMillis()
                            )
                        )
                    }
                }
            }

            // 7. Cheki Records
            val records = mutableListOf<ChekiRecordEntity>()
            val validMemberIds = members.map { it.id }.toSet()
            val validCategoryIds = categories.map { it.id }.toSet()
            if (hasTable(db, "cheki_info")) {
                db.rawQuery("SELECT * FROM cheki_info", null).use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLongOrNull("id") ?: continue
                        val memberId = c.getLongOrNull("member_id") ?: continue
                        if (memberId !in validMemberIds) continue
                        val dateMillis = c.getLongOrNull("date") ?: continue
                        val localDate = Instant.ofEpochMilli(dateMillis).atZone(ZoneOffset.UTC).toLocalDate()
                        val count = c.getIntOrDefault("count", 1).coerceAtLeast(1)
                        val eventId = c.getLongOrNull("event_id")?.takeIf { it in validEventIds }
                        val categoryId = c.getLongOrNull("category_id")?.takeIf { it in validCategoryIds }
                        val hallId = c.getLongOrNull("hall_id")?.takeIf { it in validHallIds }
                        val memo = c.getStringOrNull("memo")?.trim().orEmpty()
                        records.add(
                            ChekiRecordEntity(
                                id = id,
                                dateEpochDay = localDate.toEpochDay(),
                                memberId = memberId,
                                count = count,
                                unitPrice = 0,
                                extraCost = 0,
                                eventId = eventId,
                                categoryId = categoryId,
                                hallId = hallId,
                                memo = memo,
                                createdAt = dateMillis
                            )
                        )
                    }
                }
            }

            // 8. Cheki Photos
            val photos = mutableListOf<ChekiPhotoEntity>()
            val validRecordIds = records.map { it.id }.toSet()
            if (hasTable(db, "cheki_images")) {
                db.rawQuery("SELECT * FROM cheki_images", null).use { c ->
                    while (c.moveToNext()) {
                        val recordId = c.getLongOrNull("cheki_info_id") ?: continue
                        if (recordId !in validRecordIds) continue
                        val imgBase = extractBasename(c.getStringOrNull("image_path")) ?: continue
                        val localPath = imagesByName[imgBase] ?: continue
                        photos.add(
                            ChekiPhotoEntity(
                                recordId = recordId,
                                imagePath = localPath,
                                sortOrder = c.getIntOrDefault("sort_order", 0)
                            )
                        )
                    }
                }
            }

            if (replaceExisting) {
                dao.replaceAllData(
                    groups = groups,
                    members = members,
                    categories = categories,
                    events = events,
                    halls = halls,
                    records = records,
                    photos = photos
                )
            } else {
                mergeImportedData(dao, groups, members, categories, events, halls, records, photos)
            }

            val samePersonCount = members.mapNotNull { it.samePersonId }.toSet().size
            return ImportSummary(
                sourceFormat = "舊版拍立得備份檔",
                groupCount = groups.size,
                memberCount = members.size,
                categoryCount = categories.size,
                recordCount = records.size,
                imageCount = imagesByName.size,
                samePersonGroupCount = samePersonCount
            )
        } finally {
            db.close()
        }
    }

    private suspend fun mergeImportedData(
        dao: ChekiDao,
        groups: List<GroupEntity>,
        members: List<MemberEntity>,
        categories: List<CategoryEntity>,
        events: List<EventEntity>,
        halls: List<HallEntity>,
        records: List<ChekiRecordEntity>,
        photos: List<ChekiPhotoEntity>,
        dailyExpenses: List<DailyExpenseEntity> = emptyList()
    ) {
        val existingGroups = dao.getAllGroups().associateBy { it.name.lowercase() }.toMutableMap()
        val groupIdMap = mutableMapOf<Long, Long>()
        for (g in groups) {
            val found = existingGroups[g.name.lowercase()]
            if (found != null) {
                groupIdMap[g.id] = found.id
            } else {
                val newId = dao.insertGroup(g.copy(id = 0))
                groupIdMap[g.id] = newId
                existingGroups[g.name.lowercase()] = g.copy(id = newId)
            }
        }

        val existingCats = dao.getAllCategories().associateBy { it.name.lowercase() }.toMutableMap()
        val catIdMap = mutableMapOf<Long, Long>()
        for (c in categories) {
            val found = existingCats[c.name.lowercase()]
            if (found != null) {
                catIdMap[c.id] = found.id
            } else {
                val newId = dao.insertCategory(c.copy(id = 0))
                catIdMap[c.id] = newId
                existingCats[c.name.lowercase()] = c.copy(id = newId)
            }
        }

        val existingEvents = dao.getAllEvents().associateBy { it.name.lowercase() }.toMutableMap()
        val eventIdMap = mutableMapOf<Long, Long>()
        for (e in events) {
            val found = existingEvents[e.name.lowercase()]
            if (found != null) {
                eventIdMap[e.id] = found.id
            } else {
                val newId = dao.insertEvent(e.copy(id = 0))
                eventIdMap[e.id] = newId
                existingEvents[e.name.lowercase()] = e.copy(id = newId)
            }
        }

        val existingHalls = dao.getAllHalls().associateBy { it.name.lowercase() }.toMutableMap()
        val hallIdMap = mutableMapOf<Long, Long>()
        for (h in halls) {
            val found = existingHalls[h.name.lowercase()]
            if (found != null) {
                hallIdMap[h.id] = found.id
            } else {
                val newId = dao.insertHall(h.copy(id = 0))
                hallIdMap[h.id] = newId
                existingHalls[h.name.lowercase()] = h.copy(id = newId)
            }
        }

        val maxSamePersonId = dao.getMaxSamePersonId()
        val existingMembers = dao.getAllMembers()
            .associateBy { Pair(it.name.lowercase(), it.groupId) }
            .toMutableMap()
        val memberIdMap = mutableMapOf<Long, Long>()
        for (m in members) {
            val mappedGroup = m.groupId?.let { groupIdMap[it] }
            val key = Pair(m.name.lowercase(), mappedGroup)
            val found = existingMembers[key]
            if (found != null) {
                memberIdMap[m.id] = found.id
            } else {
                val newId = dao.insertMember(
                    m.copy(
                        id = 0,
                        groupId = mappedGroup,
                        samePersonId = m.samePersonId?.let { it + maxSamePersonId }
                    )
                )
                memberIdMap[m.id] = newId
                existingMembers[key] = m.copy(id = newId, groupId = mappedGroup)
            }
        }

        val existingRecords = dao.getAllRecords()
        val existingRecKeys = existingRecords
            .map { "${it.dateEpochDay}|${it.memberId}|${it.count}|${it.memo.trim()}" }
            .toMutableSet()
        val existingRecCreatedKeys = existingRecords
            .filter { it.createdAt > 0L }
            .map { "${it.dateEpochDay}|${it.memberId}|${it.createdAt}" }
            .toMutableSet()

        val recordIdMap = mutableMapOf<Long, Long>()
        for (r in records) {
            val mappedMember = memberIdMap[r.memberId] ?: continue
            val recKey = "${r.dateEpochDay}|$mappedMember|${r.count}|${r.memo.trim()}"
            val createdKey = if (r.createdAt > 0L) "${r.dateEpochDay}|$mappedMember|${r.createdAt}" else ""
            if (recKey in existingRecKeys || (createdKey.isNotEmpty() && createdKey in existingRecCreatedKeys)) {
                continue
            }
            val newId = dao.insertRecord(
                r.copy(
                    id = 0,
                    memberId = mappedMember,
                    eventId = r.eventId?.let { eventIdMap[it] },
                    categoryId = r.categoryId?.let { catIdMap[it] },
                    hallId = r.hallId?.let { hallIdMap[it] }
                )
            )
            existingRecKeys.add(recKey)
            if (createdKey.isNotEmpty()) existingRecCreatedKeys.add(createdKey)
            recordIdMap[r.id] = newId
        }

        for (p in photos) {
            val mappedRecord = recordIdMap[p.recordId] ?: continue
            dao.insertPhoto(p.copy(id = 0, recordId = mappedRecord))
        }

        if (dailyExpenses.isNotEmpty()) {
            val existingExpKeys = dao.getAllDailyExpenses()
                .map { Triple(it.dateEpochDay, it.title, it.amount) to it.createdAt }
                .toHashSet()
            val toInsert = dailyExpenses.filter { e ->
                (Triple(e.dateEpochDay, e.title, e.amount) to e.createdAt) !in existingExpKeys
            }.map { it.copy(id = 0) }
            if (toInsert.isNotEmpty()) {
                dao.insertDailyExpenses(toInsert)
            }
        }
    }

    /**
     * Exports a complete Cheki miLog backup ZIP containing chekilog_backup.json + all images/.
     */
    suspend fun exportChekiLogBackup(
        context: Context,
        dao: ChekiDao,
        prefs: AppPreferences? = null
    ): File = withContext(Dispatchers.IO) {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"))
        val outFile = File(exportDir, "Chekmilog_backup_$stamp.zip")
        FileOutputStream(outFile).use { fos ->
            writeChekiLogBackupToStream(dao, prefs, fos)
        }
        outFile
    }

    suspend fun exportChekiLogBackupToUri(
        context: Context,
        dao: ChekiDao,
        prefs: AppPreferences? = null,
        destUri: Uri
    ) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(destUri)?.use { os ->
            writeChekiLogBackupToStream(dao, prefs, os)
        } ?: throw IllegalArgumentException("無法寫入選擇的儲存位置")
    }

    private suspend fun writeChekiLogBackupToStream(
        dao: ChekiDao,
        prefs: AppPreferences?,
        outputStream: java.io.OutputStream
    ) {
        val groups = dao.getAllGroups()
        val members = dao.getAllMembers()
        val categories = dao.getAllCategories()
        val events = dao.getAllEvents()
        val halls = dao.getAllHalls()
        val records = dao.getAllRecords()
        val photos = dao.getAllPhotos()
        val budgets = dao.getAllBudgets()
        val dailyExpenses = dao.getAllDailyExpenses()

        val root = JSONObject()
        root.put("format", "chekilog")
        root.put("appName", "Chekmilog")
        root.put("version", 2)
        root.put("exportedAt", System.currentTimeMillis())

        prefs?.settings?.value?.let { s ->
            root.put("settings", JSONObject().apply {
                put("currencySymbol", s.currencySymbol)
                put("defaultChekiPrice", s.defaultChekiPrice)
                put("defaultMonthlyBudget", s.defaultMonthlyBudget)
                put("themeColor", s.themeColor.key)
                put("themeMode", s.themeMode)
                put("mergeSamePerson", s.mergeSamePerson)
                put("memberViewMode", s.memberViewMode.key)
                put("memberSortMode", s.memberSortMode.key)
                put("pinFavoritesFirst", s.pinFavoritesFirst)
            })
        }

        root.put("groups", JSONArray().apply {
            groups.forEach { g ->
                put(JSONObject().apply {
                    put("id", g.id)
                    put("name", g.name)
                    put("sortOrder", g.sortOrder)
                })
            }
        })

        root.put("categories", JSONArray().apply {
            categories.forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("isDefaultTallyTarget", c.isDefaultTallyTarget)
                    put("defaultUnitPrice", c.defaultUnitPrice)
                    put("sortOrder", c.sortOrder)
                })
            }
        })

        root.put("events", JSONArray().apply {
            events.forEach { e ->
                put(JSONObject().apply {
                    put("id", e.id)
                    put("name", e.name)
                    put("imageName", extractBasename(e.imagePath) ?: JSONObject.NULL)
                    put("lastUsedAt", e.lastUsedAt)
                })
            }
        })

        root.put("halls", JSONArray().apply {
            halls.forEach { h ->
                put(JSONObject().apply {
                    put("id", h.id)
                    put("name", h.name)
                    put("address", h.address ?: JSONObject.NULL)
                    put("latitude", h.latitude ?: JSONObject.NULL)
                    put("longitude", h.longitude ?: JSONObject.NULL)
                    put("countryCode", h.countryCode ?: JSONObject.NULL)
                    put("lastUsedAt", h.lastUsedAt)
                })
            }
        })

        root.put("members", JSONArray().apply {
            members.forEach { m ->
                put(JSONObject().apply {
                    put("id", m.id)
                    put("name", m.name)
                    put("groupId", m.groupId ?: JSONObject.NULL)
                    put("red", m.red)
                    put("green", m.green)
                    put("blue", m.blue)
                    put("imageName", extractBasename(m.imagePath) ?: JSONObject.NULL)
                    put("hashtag", m.hashtag ?: JSONObject.NULL)
                    put("isFavorite", m.isFavorite)
                    put("favoriteOrder", m.favoriteOrder)
                    put("isHidden", m.isHidden)
                    put("sortOrder", m.sortOrder)
                    put("samePersonId", m.samePersonId ?: JSONObject.NULL)
                    put("samePersonOrder", m.samePersonOrder)
                    put("defaultUnitPrice", m.defaultUnitPrice)
                    put("createdAt", m.createdAt)
                })
            }
        })

        root.put("records", JSONArray().apply {
            records.forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id)
                    put("dateEpochDay", r.dateEpochDay)
                    put("memberId", r.memberId)
                    put("count", r.count)
                    put("unitPrice", r.unitPrice)
                    put("extraCost", r.extraCost)
                    put("eventId", r.eventId ?: JSONObject.NULL)
                    put("categoryId", r.categoryId ?: JSONObject.NULL)
                    put("hallId", r.hallId ?: JSONObject.NULL)
                    put("memo", r.memo)
                    put("createdAt", r.createdAt)
                })
            }
        })

        root.put("photos", JSONArray().apply {
            photos.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("recordId", p.recordId)
                    put("imageName", extractBasename(p.imagePath) ?: "")
                    put("sortOrder", p.sortOrder)
                })
            }
        })

        root.put("budgets", JSONArray().apply {
            budgets.forEach { b ->
                put(JSONObject().apply {
                    put("yearMonth", b.yearMonth)
                    put("budgetAmount", b.budgetAmount)
                })
            }
        })

        root.put("dailyExpenses", JSONArray().apply {
            dailyExpenses.forEach { d ->
                put(JSONObject().apply {
                    put("id", d.id)
                    put("dateEpochDay", d.dateEpochDay)
                    put("title", d.title)
                    put("amount", d.amount)
                    put("receiptImageNames", JSONArray().apply {
                        d.receiptPathList.forEach { path ->
                            extractBasename(path)?.let { put(it) }
                        }
                    })
                    put("note", d.note)
                    put("createdAt", d.createdAt)
                })
            }
        })

        val imageFiles = mutableSetOf<File>()
        members.mapNotNull { it.imagePath }.forEach { File(it).takeIf { f -> f.exists() }?.let(imageFiles::add) }
        events.mapNotNull { it.imagePath }.forEach { File(it).takeIf { f -> f.exists() }?.let(imageFiles::add) }
        photos.map { it.imagePath }.forEach { File(it).takeIf { f -> f.exists() }?.let(imageFiles::add) }
        dailyExpenses.flatMap { it.receiptPathList }.forEach { File(it).takeIf { f -> f.exists() }?.let(imageFiles::add) }

        ZipOutputStream(BufferedOutputStream(outputStream)).use { zos ->
            zos.putNextEntry(ZipEntry("chekilog_backup.json"))
            zos.write(root.toString(2).toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            val buffer = ByteArray(16 * 1024)
            imageFiles.forEach { img ->
                zos.putNextEntry(ZipEntry("images/${img.name}"))
                FileInputStream(img).use { fis ->
                    var len: Int
                    while (fis.read(buffer).also { len = it } > 0) {
                        zos.write(buffer, 0, len)
                    }
                }
                zos.closeEntry()
            }
        }
    }

    private suspend fun importChekiLogJson(
        jsonFile: File,
        imagesByName: Map<String, String>,
        dao: ChekiDao,
        prefs: AppPreferences?,
        replaceExisting: Boolean
    ): ImportSummary {
        val root = JSONObject(jsonFile.readText(Charsets.UTF_8))
        val groups = mutableListOf<GroupEntity>()
        root.optJSONArray("groups")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                groups.add(GroupEntity(o.getLong("id"), o.getString("name"), o.optInt("sortOrder", i)))
            }
        }

        val categories = mutableListOf<CategoryEntity>()
        root.optJSONArray("categories")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                categories.add(
                    CategoryEntity(
                        id = o.getLong("id"),
                        name = o.getString("name"),
                        isDefaultTallyTarget = o.optBoolean("isDefaultTallyTarget", true),
                        defaultUnitPrice = o.optInt("defaultUnitPrice", 0),
                        sortOrder = o.optInt("sortOrder", i)
                    )
                )
            }
        }

        val events = mutableListOf<EventEntity>()
        root.optJSONArray("events")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val imgName = o.optString("imageName", "").takeIf { it.isNotBlank() && it != "null" }
                events.add(
                    EventEntity(
                        id = o.getLong("id"),
                        name = o.getString("name"),
                        imagePath = imgName?.let { imagesByName[it] },
                        lastUsedAt = o.optLong("lastUsedAt", System.currentTimeMillis())
                    )
                )
            }
        }

        val halls = mutableListOf<HallEntity>()
        root.optJSONArray("halls")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                halls.add(
                    HallEntity(
                        id = o.getLong("id"),
                        name = o.getString("name"),
                        address = o.optString("address", "").takeIf { it.isNotBlank() && it != "null" },
                        latitude = if (o.isNull("latitude")) null else o.optDouble("latitude"),
                        longitude = if (o.isNull("longitude")) null else o.optDouble("longitude"),
                        countryCode = o.optString("countryCode", "").takeIf { it.isNotBlank() && it != "null" },
                        lastUsedAt = o.optLong("lastUsedAt", System.currentTimeMillis())
                    )
                )
            }
        }

        val members = mutableListOf<MemberEntity>()
        root.optJSONArray("members")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val imgName = o.optString("imageName", "").takeIf { it.isNotBlank() && it != "null" }
                members.add(
                    MemberEntity(
                        id = o.getLong("id"),
                        name = o.getString("name"),
                        groupId = if (o.isNull("groupId")) null else o.getLong("groupId"),
                        red = o.optInt("red", 236),
                        green = o.optInt("green", 72),
                        blue = o.optInt("blue", 153),
                        imagePath = imgName?.let { imagesByName[it] },
                        hashtag = o.optString("hashtag", "").takeIf { it.isNotBlank() && it != "null" },
                        isFavorite = o.optBoolean("isFavorite", false),
                        favoriteOrder = o.optInt("favoriteOrder", 0),
                        isHidden = o.optBoolean("isHidden", false),
                        sortOrder = o.optInt("sortOrder", i),
                        samePersonId = if (o.isNull("samePersonId")) null else o.getInt("samePersonId"),
                        samePersonOrder = o.optInt("samePersonOrder", 0),
                        defaultUnitPrice = o.optInt("defaultUnitPrice", 0),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }

        val records = mutableListOf<ChekiRecordEntity>()
        root.optJSONArray("records")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                records.add(
                    ChekiRecordEntity(
                        id = o.getLong("id"),
                        dateEpochDay = o.getLong("dateEpochDay"),
                        memberId = o.getLong("memberId"),
                        count = o.optInt("count", 1),
                        unitPrice = o.optInt("unitPrice", 0),
                        extraCost = o.optInt("extraCost", 0),
                        eventId = if (o.isNull("eventId")) null else o.getLong("eventId"),
                        categoryId = if (o.isNull("categoryId")) null else o.getLong("categoryId"),
                        hallId = if (o.isNull("hallId")) null else o.getLong("hallId"),
                        memo = o.optString("memo", ""),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }

        val photos = mutableListOf<ChekiPhotoEntity>()
        root.optJSONArray("photos")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val imgName = o.optString("imageName", "")
                val localPath = imagesByName[imgName] ?: continue
                photos.add(
                    ChekiPhotoEntity(
                        recordId = o.getLong("recordId"),
                        imagePath = localPath,
                        sortOrder = o.optInt("sortOrder", 0)
                    )
                )
            }
        }

        val budgets = mutableListOf<MonthlyBudgetEntity>()
        root.optJSONArray("budgets")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                budgets.add(MonthlyBudgetEntity(o.getString("yearMonth"), o.getInt("budgetAmount")))
            }
        }

        val dailyExpenses = mutableListOf<DailyExpenseEntity>()
        root.optJSONArray("dailyExpenses")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val receiptPaths = mutableListOf<String>()
                o.optJSONArray("receiptImageNames")?.let { imgArr ->
                    for (j in 0 until imgArr.length()) {
                        val imgName = imgArr.optString(j, "")
                        imagesByName[imgName]?.let { receiptPaths.add(it) }
                    }
                }
                dailyExpenses.add(
                    DailyExpenseEntity(
                        id = o.optLong("id", (i + 1).toLong()),
                        dateEpochDay = o.getLong("dateEpochDay"),
                        title = o.optString("title", "門票"),
                        amount = o.optInt("amount", 0),
                        receiptImagePaths = receiptPaths.joinToString("|"),
                        note = o.optString("note", ""),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }

        if (replaceExisting) {
            dao.replaceAllData(groups, members, categories, events, halls, records, photos, budgets, dailyExpenses)
            root.optJSONObject("settings")?.let { s ->
                prefs?.let { p ->
                    s.optString("currencySymbol", "").takeIf { it.isNotBlank() }?.let(p::setCurrencySymbol)
                    if (s.has("defaultChekiPrice")) p.setDefaultChekiPrice(s.optInt("defaultChekiPrice", 70))
                    if (s.has("defaultMonthlyBudget")) p.setDefaultMonthlyBudget(s.optInt("defaultMonthlyBudget", 3000))
                    s.optString("themeColor", "").takeIf { it.isNotBlank() }?.let { p.setThemeColor(OshiColorOption.fromKey(it)) }
                    if (s.has("themeMode")) p.setThemeMode(s.optInt("themeMode", 0))
                    if (s.has("mergeSamePerson")) p.setMergeSamePerson(s.optBoolean("mergeSamePerson", true))
                    s.optString("memberViewMode", "").takeIf { it.isNotBlank() }?.let { p.setMemberViewMode(MemberViewMode.fromKey(it)) }
                    s.optString("memberSortMode", "").takeIf { it.isNotBlank() }?.let { p.setMemberSortMode(MemberSortMode.fromKey(it)) }
                    if (s.has("pinFavoritesFirst")) p.setPinFavoritesFirst(s.optBoolean("pinFavoritesFirst", true))
                }
            }
        } else {
            mergeImportedData(dao, groups, members, categories, events, halls, records, photos, dailyExpenses)
            if (budgets.isNotEmpty()) dao.upsertBudgets(budgets)
        }

        return ImportSummary(
            sourceFormat = "Chekmilog 完整備份 (.zip)",
            groupCount = groups.size,
            memberCount = members.size,
            categoryCount = categories.size,
            recordCount = records.size,
            imageCount = imagesByName.size,
            samePersonGroupCount = members.mapNotNull { it.samePersonId }.toSet().size
        )
    }

    private fun parseCsvRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val cleanText = text.removePrefix("\uFEFF")
        while (i < cleanText.length) {
            val c = cleanText[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < cleanText.length && cleanText[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                    }
                    '\r' -> { /* skip */ }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        if (currentRow.any { it.isNotBlank() }) rows.add(currentRow.toList())
                        currentRow.clear()
                    }
                    else -> field.append(c)
                }
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            if (currentRow.any { it.isNotBlank() }) rows.add(currentRow.toList())
        }
        return rows
    }

    private suspend fun importCsvFile(
        csvFile: File,
        dao: ChekiDao,
        replaceExisting: Boolean
    ): ImportSummary {
        val rows = parseCsvRows(csvFile.readText(Charsets.UTF_8))
        if (rows.size < 2) {
            throw IllegalArgumentException("CSV 檔案沒有可匯入的資料列")
        }
        val header = rows.first().map { it.trim() }
        val dateIdx = header.indexOfFirst { it.contains("日期") || it.equals("date", true) }.takeIf { it >= 0 } ?: 0
        val memberIdx = header.indexOfFirst { it.contains("成員") || it.equals("member", true) }.takeIf { it >= 0 } ?: 1
        val groupIdx = header.indexOfFirst { it.contains("團體") || it.equals("group", true) }
        val catIdx = header.indexOfFirst { it.contains("分類") || it.equals("category", true) }
        val countIdx = header.indexOfFirst { it.contains("張數") || it.equals("count", true) }
        val unitPriceIdx = header.indexOfFirst { it.contains("單價") || it.equals("unitPrice", true) }
        val extraCostIdx = header.indexOfFirst { it.contains("額外") || it.equals("extraCost", true) }
        val eventIdx = header.indexOfFirst { it.contains("活動") || it.equals("event", true) }
        val hallIdx = header.indexOfFirst { it.contains("場地") || it.contains("LiveHouse", true) || it.equals("hall", true) }
        val memoIdx = header.indexOfFirst { it.contains("備註") || it.equals("memo", true) }

        fun List<String>.col(idx: Int): String = if (idx in indices) this[idx].trim() else ""

        val groupNameToId = mutableMapOf<String, Long>()
        val groups = mutableListOf<GroupEntity>()
        val catNameToId = mutableMapOf<String, Long>()
        val categories = mutableListOf<CategoryEntity>()
        val eventNameToId = mutableMapOf<String, Long>()
        val events = mutableListOf<EventEntity>()
        val hallNameToId = mutableMapOf<String, Long>()
        val halls = mutableListOf<HallEntity>()
        val memberKeyToId = mutableMapOf<Pair<String, Long?>, Long>()
        val members = mutableListOf<MemberEntity>()
        val records = mutableListOf<ChekiRecordEntity>()

        for (rIdx in 1 until rows.size) {
            val row = rows[rIdx]
            val dateStr = row.col(dateIdx).replace('/', '-')
            val localDate = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: continue
            val memberName = row.col(memberIdx)
            if (memberName.isBlank()) continue

            val gName = row.col(groupIdx)
            val groupId = if (gName.isNotBlank()) {
                groupNameToId.getOrPut(gName) {
                    val nid = (groups.size + 1).toLong()
                    groups.add(GroupEntity(id = nid, name = gName, sortOrder = groups.size))
                    nid
                }
            } else null

            val cName = row.col(catIdx).ifBlank { "拍立得" }
            val catId = catNameToId.getOrPut(cName) {
                val nid = (categories.size + 1).toLong()
                categories.add(CategoryEntity(id = nid, name = cName, sortOrder = categories.size))
                nid
            }

            val eName = row.col(eventIdx)
            val eventId = if (eName.isNotBlank()) {
                eventNameToId.getOrPut(eName) {
                    val nid = (events.size + 1).toLong()
                    events.add(EventEntity(id = nid, name = eName))
                    nid
                }
            } else null

            val hName = row.col(hallIdx)
            val hallId = if (hName.isNotBlank()) {
                hallNameToId.getOrPut(hName) {
                    val nid = (halls.size + 1).toLong()
                    halls.add(HallEntity(id = nid, name = hName))
                    nid
                }
            } else null

            val mKey = Pair(memberName, groupId)
            val memberId = memberKeyToId.getOrPut(mKey) {
                val nid = (members.size + 1).toLong()
                members.add(MemberEntity(id = nid, name = memberName, groupId = groupId, sortOrder = members.size))
                nid
            }

            val cnt = row.col(countIdx).toIntOrNull()?.coerceAtLeast(1) ?: 1
            val uPrice = row.col(unitPriceIdx).toIntOrNull() ?: 0
            val eCost = row.col(extraCostIdx).toIntOrNull()?.coerceAtLeast(0) ?: 0
            val memo = row.col(memoIdx)

            records.add(
                ChekiRecordEntity(
                    id = (records.size + 1).toLong(),
                    dateEpochDay = localDate.toEpochDay(),
                    memberId = memberId,
                    count = cnt,
                    unitPrice = if (uPrice > 0) uPrice else 0,
                    extraCost = eCost,
                    eventId = eventId,
                    categoryId = catId,
                    hallId = hallId,
                    memo = memo
                )
            )
        }

        if (records.isEmpty()) {
            throw IllegalArgumentException("找不到有效的紀錄列，請確認 CSV 欄位格式（日期、成員等）")
        }

        if (replaceExisting) {
            dao.replaceAllData(groups, members, categories, events, halls, records, emptyList())
        } else {
            mergeImportedData(dao, groups, members, categories, events, halls, records, emptyList())
        }

        return ImportSummary(
            sourceFormat = "CSV 報表 (.csv)",
            groupCount = groups.size,
            memberCount = members.size,
            categoryCount = categories.size,
            recordCount = records.size,
            imageCount = 0,
            samePersonGroupCount = 0
        )
    }

    suspend fun exportCsv(context: Context, dao: ChekiDao, defaultChekiPrice: Int = 70): File = withContext(Dispatchers.IO) {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"))
        val outFile = File(exportDir, "Chekmilog_records_$stamp.csv")
        outFile.writeText(buildCsvContent(dao, defaultChekiPrice), Charsets.UTF_8)
        outFile
    }

    suspend fun exportCsvToUri(context: Context, dao: ChekiDao, defaultChekiPrice: Int = 70, destUri: Uri) = withContext(Dispatchers.IO) {
        val content = buildCsvContent(dao, defaultChekiPrice)
        context.contentResolver.openOutputStream(destUri)?.use { os ->
            os.write(content.toByteArray(Charsets.UTF_8))
        } ?: throw IllegalArgumentException("無法寫入選擇的 CSV 檔案位置")
    }

    private suspend fun buildCsvContent(dao: ChekiDao, defaultChekiPrice: Int): String {
        val groups = dao.getAllGroups().associateBy { it.id }
        val members = dao.getAllMembers().associateBy { it.id }
        val categories = dao.getAllCategories().associateBy { it.id }
        val events = dao.getAllEvents().associateBy { it.id }
        val halls = dao.getAllHalls().associateBy { it.id }
        val records = dao.getAllRecords()

        fun csvEscape(s: String): String {
            return if (s.contains(",") || s.contains("\"") || s.contains("\n")) {
                "\"${s.replace("\"", "\"\"")}\""
            } else s
        }

        val sb = StringBuilder()
        sb.append('\uFEFF') // UTF-8 BOM for Excel
        sb.appendLine("日期,成員,團體,分類,張數,單價,額外花費,總花費,活動,場地,備註")
        for (r in records) {
            val dateStr = LocalDate.ofEpochDay(r.dateEpochDay).toString()
            val member = members[r.memberId]
            val cat = r.categoryId?.let { categories[it] }
            val groupName = member?.groupId?.let { groups[it]?.name }.orEmpty()
            val catName = cat?.name.orEmpty()
            val eventName = r.eventId?.let { events[it]?.name }.orEmpty()
            val hallName = r.hallId?.let { halls[it]?.name }.orEmpty()
            val effUnit = when {
                r.unitPrice < 0 -> 0
                r.unitPrice > 0 -> r.unitPrice
                (member?.defaultUnitPrice ?: 0) > 0 -> member!!.defaultUnitPrice
                (cat?.defaultUnitPrice ?: 0) > 0 -> cat!!.defaultUnitPrice
                else -> defaultChekiPrice
            }
            val effTotal = r.count * effUnit + r.extraCost
            sb.appendLine(
                listOf(
                    dateStr,
                    member?.name.orEmpty(),
                    groupName,
                    catName,
                    r.count.toString(),
                    effUnit.toString(),
                    r.extraCost.toString(),
                    effTotal.toString(),
                    eventName,
                    hallName,
                    r.memo
                ).joinToString(",") { csvEscape(it) }
            )
        }

        return sb.toString()
    }
}
