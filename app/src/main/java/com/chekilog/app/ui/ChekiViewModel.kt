package com.chekilog.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chekilog.app.ChekiLogApp
import com.chekilog.app.data.*
import com.chekilog.app.share.ShareCardRenderer
import com.chekilog.app.sync.CloudSyncMeta
import com.chekilog.app.sync.GoogleDriveSyncManager
import com.chekilog.app.transfer.BackupManager
import com.chekilog.app.transfer.ImportSummary
import com.chekilog.app.update.AppUpdater
import com.chekilog.app.update.ReleaseInfo
import com.chekilog.app.update.UpdateCheckResult
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

data class CloudSyncUiState(
    val accountEmail: String? = null,
    val accountName: String? = null,
    val accountPhotoUrl: String? = null,
    val isSyncing: Boolean = false,
    val conflictMeta: CloudSyncMeta? = null
) {
    val isSignedIn: Boolean get() = !accountEmail.isNullOrBlank()
}

data class UpdateUiState(
    val isChecking: Boolean = false,
    val availableRelease: ReleaseInfo? = null,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val downloadedApkFile: File? = null,
    val needsInstallPermissionHint: Boolean = false
)

data class ChekiUiState(
    val groups: List<GroupEntity> = emptyList(),
    val members: List<MemberEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val events: List<EventEntity> = emptyList(),
    val halls: List<HallEntity> = emptyList(),
    val records: List<ChekiRecordEntity> = emptyList(),
    val photosByRecord: Map<Long, List<ChekiPhotoEntity>> = emptyMap(),
    val dailyExpenses: List<DailyExpenseEntity> = emptyList(),
    val budgetsByMonth: Map<String, Int> = emptyMap(),
    val settings: UserSettings = UserSettings(),
    val isImporting: Boolean = false,
    val lastImportSummary: ImportSummary? = null,
    val pendingExternalImportUri: Uri? = null,
    val snackbarMessage: String? = null,
    val updateState: UpdateUiState = UpdateUiState(),
    val cloudSync: CloudSyncUiState = CloudSyncUiState()
) {
    val groupMap: Map<Long, GroupEntity> get() = groups.associateBy { it.id }
    val memberMap: Map<Long, MemberEntity> get() = members.associateBy { it.id }
    val categoryMap: Map<Long, CategoryEntity> get() = categories.associateBy { it.id }
    val eventMap: Map<Long, EventEntity> get() = events.associateBy { it.id }
    val hallMap: Map<Long, HallEntity> get() = halls.associateBy { it.id }
    val dailyExpensesByDay: Map<Long, List<DailyExpenseEntity>> get() = dailyExpenses.groupBy { it.dateEpochDay }

    fun dailyTicketCostForDay(epochDay: Long): Int {
        return dailyExpensesByDay[epochDay]?.sumOf { it.amount } ?: 0
    }

    fun budgetForMonth(ym: YearMonth): Int {
        return budgetsByMonth[ym.toString()] ?: settings.defaultMonthlyBudget
    }

    /**
     * Fallback unit price when a record does not specify a custom per-day price:
     * Member default price > Category default price > Global default price (HK$70).
     */
    fun fallbackUnitPrice(memberId: Long?, categoryId: Long?): Int {
        val mPrice = memberId?.let { memberMap[it]?.defaultUnitPrice } ?: 0
        if (mPrice > 0) return mPrice
        val cPrice = categoryId?.let { categoryMap[it]?.defaultUnitPrice } ?: 0
        if (cPrice > 0) return cPrice
        return settings.defaultChekiPrice
    }

    /**
     * Effective unit price for a record:
     * - unitPrice < 0  => explicitly free (0)
     * - unitPrice > 0  => per-record / per-day custom override (e.g. HK$80)
     * - unitPrice == 0 => dynamically follows fallbackUnitPrice (Member > Category > Global HK$70)
     */
    fun effectiveUnitPrice(record: ChekiRecordEntity): Int {
        if (record.unitPrice < 0) return 0
        if (record.unitPrice > 0) return record.unitPrice
        return fallbackUnitPrice(record.memberId, record.categoryId)
    }

    fun effectiveTotalCost(record: ChekiRecordEntity): Int {
        return record.count * effectiveUnitPrice(record) + record.extraCost
    }
}

class ChekiViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ChekiLogApp
    private val dao = app.database.dao()
    val prefs = app.preferences

    private val _isImporting = MutableStateFlow(false)
    private val _lastImportSummary = MutableStateFlow<ImportSummary?>(null)
    private val _pendingExternalImportUri = MutableStateFlow<Uri?>(null)
    private val _snackbarMessage = MutableStateFlow<String?>(null)
    private val _updateState = MutableStateFlow(UpdateUiState())
    private val _cloudSync = MutableStateFlow(loadInitialCloudState())
    private var startupUpdateChecked = false
    private var startupSyncChecked = false
    private var autoSyncJob: Job? = null

    private fun loadInitialCloudState(): CloudSyncUiState {
        val acct = GoogleDriveSyncManager.getSignedInAccount(app)
        return CloudSyncUiState(
            accountEmail = acct?.email,
            accountName = acct?.displayName ?: acct?.email,
            accountPhotoUrl = acct?.photoUrl?.toString()
        )
    }

    private val dbFlow = combine(
        dao.observeGroups(),
        dao.observeMembers(),
        dao.observeCategories(),
        dao.observeEvents(),
        dao.observeHalls()
    ) { groups, members, categories, events, halls ->
        DbCore(groups, members, categories, events, halls)
    }

    private val recordsFlow = combine(
        dao.observeRecords(),
        dao.observePhotos(),
        dao.observeBudgets(),
        dao.observeDailyExpenses(),
        prefs.settings
    ) { records, photos, budgets, expenses, settings ->
        DbRecords(records, photos.groupBy { it.recordId }, expenses, budgets.associate { it.yearMonth to it.budgetAmount }, settings)
    }

    private val transientFlow = combine(
        _isImporting,
        _lastImportSummary,
        _pendingExternalImportUri,
        _snackbarMessage,
        combine(_updateState, _cloudSync) { u, c -> Pair(u, c) }
    ) { importing, summary, extUri, snack, uc ->
        TransientUi(importing, summary, extUri, snack, uc.first, uc.second)
    }

    val uiState: StateFlow<ChekiUiState> = combine(
        dbFlow,
        recordsFlow,
        transientFlow
    ) { core, rec, tr ->
        ChekiUiState(
            groups = core.groups,
            members = core.members,
            categories = core.categories,
            events = core.events,
            halls = core.halls,
            records = rec.records,
            photosByRecord = rec.photosByRecord,
            dailyExpenses = rec.dailyExpenses,
            budgetsByMonth = rec.budgets,
            settings = rec.settings,
            isImporting = tr.isImporting,
            lastImportSummary = tr.lastImportSummary,
            pendingExternalImportUri = tr.pendingExternalImportUri,
            snackbarMessage = tr.snackbarMessage,
            updateState = tr.updateState,
            cloudSync = tr.cloudSync
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ChekiUiState())

    private data class DbCore(
        val groups: List<GroupEntity>,
        val members: List<MemberEntity>,
        val categories: List<CategoryEntity>,
        val events: List<EventEntity>,
        val halls: List<HallEntity>
    )

    private data class DbRecords(
        val records: List<ChekiRecordEntity>,
        val photosByRecord: Map<Long, List<ChekiPhotoEntity>>,
        val dailyExpenses: List<DailyExpenseEntity>,
        val budgets: Map<String, Int>,
        val settings: UserSettings
    )

    private data class TransientUi(
        val isImporting: Boolean,
        val lastImportSummary: ImportSummary?,
        val pendingExternalImportUri: Uri?,
        val snackbarMessage: String?,
        val updateState: UpdateUiState,
        val cloudSync: CloudSyncUiState
    )

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun clearMessage() {
        _snackbarMessage.value = null
    }

    fun clearImportSummary() {
        _lastImportSummary.value = null
    }

    fun setPendingExternalImport(uri: Uri?) {
        _pendingExternalImportUri.value = uri
    }

    // --- Records CRUD ---
    fun saveRecord(
        existingId: Long? = null,
        date: LocalDate,
        memberId: Long,
        count: Int,
        unitPrice: Int,
        extraCost: Int,
        categoryId: Long?,
        eventName: String,
        hallName: String,
        memo: String,
        photoPaths: List<String>
    ) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val trimmedEvent = eventName.trim()
            val eventId = if (trimmedEvent.isNotEmpty()) {
                val found = dao.findEventByName(trimmedEvent)
                if (found != null) {
                    dao.touchEvent(found.id, now)
                    found.id
                } else {
                    dao.insertEvent(EventEntity(name = trimmedEvent, lastUsedAt = now))
                }
            } else null

            val trimmedHall = hallName.trim()
            val hallId = if (trimmedHall.isNotEmpty()) {
                val found = dao.findHallByName(trimmedHall)
                if (found != null) {
                    dao.touchHall(found.id, now)
                    found.id
                } else {
                    dao.insertHall(HallEntity(name = trimmedHall, lastUsedAt = now))
                }
            } else null

            val entity = ChekiRecordEntity(
                id = existingId ?: 0L,
                dateEpochDay = date.toEpochDay(),
                memberId = memberId,
                count = count.coerceAtLeast(1),
                unitPrice = unitPrice.coerceAtLeast(-1),
                extraCost = extraCost.coerceAtLeast(0),
                eventId = eventId,
                categoryId = categoryId,
                hallId = hallId,
                memo = memo.trim(),
                createdAt = now
            )

            val savedId = if (existingId != null && existingId > 0L) {
                dao.updateRecord(entity)
                existingId
            } else {
                dao.insertRecord(entity)
            }

            dao.deletePhotosForRecord(savedId)
            if (photoPaths.isNotEmpty()) {
                dao.insertPhotos(
                    photoPaths.mapIndexed { idx, path ->
                        ChekiPhotoEntity(recordId = savedId, imagePath = path, sortOrder = idx)
                    }
                )
            }
            showMessage(if (existingId != null) "已更新拍立得紀錄" else "已新增拍立得紀錄")
            markLocalModifiedAndScheduleSync()
        }
    }

    fun deleteRecord(record: ChekiRecordEntity) {
        viewModelScope.launch {
            dao.deleteRecord(record)
            showMessage("已刪除紀錄")
            markLocalModifiedAndScheduleSync()
        }
    }

    // --- Daily Ticket / Transfer Receipt Expenses ---
    fun saveDailyExpense(
        existingId: Long? = null,
        date: LocalDate,
        title: String,
        amount: Int,
        receiptPaths: List<String>,
        note: String
    ) {
        viewModelScope.launch {
            val entity = DailyExpenseEntity(
                id = existingId ?: 0L,
                dateEpochDay = date.toEpochDay(),
                title = title.trim().ifEmpty { "門票" },
                amount = amount.coerceAtLeast(0),
                receiptImagePaths = receiptPaths.joinToString("|"),
                note = note.trim(),
                createdAt = System.currentTimeMillis()
            )
            if (existingId != null && existingId > 0L) {
                dao.updateDailyExpense(entity)
                showMessage("已更新門票／過數紀錄")
            } else {
                dao.insertDailyExpense(entity)
                showMessage("已記下門票／過數紀錄")
            }
            markLocalModifiedAndScheduleSync()
        }
    }

    fun deleteDailyExpense(expense: DailyExpenseEntity) {
        viewModelScope.launch {
            dao.deleteDailyExpense(expense)
            showMessage("已刪除門票／過數紀錄")
            markLocalModifiedAndScheduleSync()
        }
    }

    fun deleteEvent(event: EventEntity) {
        viewModelScope.launch {
            dao.clearEventFromRecords(event.id)
            dao.deleteEvent(event)
            showMessage("已清除活動「${event.name}」")
        }
    }

    fun saveHall(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val found = dao.findHallByName(trimmed)
            val now = System.currentTimeMillis()
            if (found != null) {
                dao.touchHall(found.id, now)
            } else {
                dao.insertHall(HallEntity(name = trimmed, lastUsedAt = now))
            }
            showMessage("已記下 LiveHouse「$trimmed」")
        }
    }

    fun deleteHall(hall: HallEntity) {
        viewModelScope.launch {
            dao.clearHallFromRecords(hall.id)
            dao.deleteHall(hall)
            showMessage("已刪除場地「${hall.name}」")
        }
    }

    // --- Members & Groups ---
    fun saveGroup(name: String, existing: GroupEntity? = null) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            if (existing != null) {
                dao.updateGroup(existing.copy(name = trimmed))
            } else {
                val nextOrder = (uiState.value.groups.maxOfOrNull { it.sortOrder } ?: -1) + 1
                dao.insertGroup(GroupEntity(name = trimmed, sortOrder = nextOrder))
            }
            showMessage("已儲存團體「$trimmed」")
        }
    }

    fun deleteGroup(group: GroupEntity) {
        viewModelScope.launch {
            dao.deleteGroup(group)
            showMessage("已刪除團體「${group.name}」")
        }
    }

    fun saveMember(member: MemberEntity) {
        viewModelScope.launch {
            if (member.id > 0L) {
                dao.updateMember(member)
                showMessage("已更新成員「${member.name}」")
            } else {
                val nextOrder = (uiState.value.members.maxOfOrNull { it.sortOrder } ?: -1) + 1
                dao.insertMember(member.copy(sortOrder = nextOrder))
                showMessage("已新增成員「${member.name}」")
            }
            markLocalModifiedAndScheduleSync()
        }
    }

    fun toggleFavorite(member: MemberEntity) {
        viewModelScope.launch {
            val nextFav = !member.isFavorite
            val nextOrder = if (nextFav) (uiState.value.members.filter { it.isFavorite }.maxOfOrNull { it.favoriteOrder } ?: -1) + 1 else 0
            dao.updateMember(member.copy(isFavorite = nextFav, favoriteOrder = nextOrder))
            markLocalModifiedAndScheduleSync()
        }
    }

    fun setMemberHidden(member: MemberEntity, hidden: Boolean) {
        viewModelScope.launch {
            dao.updateMember(member.copy(isHidden = hidden))
            showMessage(
                if (hidden) "已典藏隱藏「${member.name}」（總張數與花費不變）"
                else "已恢復顯示「${member.name}」"
            )
            markLocalModifiedAndScheduleSync()
        }
    }

    fun setMembersHidden(memberIds: Set<Long>, hidden: Boolean) {
        if (memberIds.isEmpty()) return
        viewModelScope.launch {
            val targets = dao.getAllMembers().filter { it.id in memberIds }
            if (targets.isNotEmpty()) {
                dao.updateMembers(targets.map { it.copy(isHidden = hidden) })
                showMessage(
                    if (hidden) "已典藏隱藏 ${targets.size} 位成員（總張數與花費不變）"
                    else "已恢復顯示 ${targets.size} 位成員"
                )
                markLocalModifiedAndScheduleSync()
            }
        }
    }

    fun saveMemberManualOrder(orderedMemberIds: List<Long>) {
        viewModelScope.launch {
            val currentMap = dao.getAllMembers().associateBy { it.id }
            val updated = orderedMemberIds.mapIndexedNotNull { idx, id ->
                currentMap[id]?.copy(sortOrder = idx)
            }
            if (updated.isNotEmpty()) {
                dao.updateMembers(updated)
                markLocalModifiedAndScheduleSync()
            }
        }
    }

    fun deleteMember(member: MemberEntity) {
        viewModelScope.launch {
            dao.deleteRecordsForMember(member.id)
            dao.deleteMember(member)
            showMessage("已刪除成員「${member.name}」及其紀錄")
            markLocalModifiedAndScheduleSync()
        }
    }

    fun linkSamePerson(memberIds: List<Long>) {
        if (memberIds.size < 2) return
        viewModelScope.launch {
            val currentMembers = dao.getAllMembers().filter { it.id in memberIds }
            val existingSameId = currentMembers.mapNotNull { it.samePersonId }.firstOrNull()
            val targetSameId = existingSameId ?: (dao.getMaxSamePersonId() + 1)
            memberIds.forEachIndexed { idx, mid ->
                dao.updateMemberSamePerson(mid, targetSameId, idx)
            }
            showMessage("已將 ${memberIds.size} 個成員資料合併為同一人")
        }
    }

    fun unlinkSamePerson(memberId: Long) {
        viewModelScope.launch {
            val target = dao.getAllMembers().find { it.id == memberId } ?: return@launch
            val sid = target.samePersonId ?: return@launch
            dao.updateMemberSamePerson(memberId, null, 0)
            // If only 1 member remains in this samePersonId group, clear it too
            val remaining = dao.getAllMembers().filter { it.samePersonId == sid && it.id != memberId }
            if (remaining.size == 1) {
                dao.updateMemberSamePerson(remaining.first().id, null, 0)
            }
            showMessage("已解除「${target.name}」的同一人合併")
        }
    }

    // --- Categories & Unit Price ---
    fun saveCategory(name: String, defaultPrice: Int, existing: CategoryEntity? = null) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            if (existing != null) {
                dao.updateCategory(existing.copy(name = trimmed, defaultUnitPrice = defaultPrice.coerceAtLeast(0)))
            } else {
                val nextOrder = (uiState.value.categories.maxOfOrNull { it.sortOrder } ?: -1) + 1
                dao.insertCategory(CategoryEntity(name = trimmed, defaultUnitPrice = defaultPrice.coerceAtLeast(0), sortOrder = nextOrder))
            }
            showMessage("已儲存分類「$trimmed」")
        }
    }

    fun deleteCategory(category: CategoryEntity) {
        viewModelScope.launch {
            dao.deleteCategory(category)
            showMessage("已刪除分類「${category.name}」")
        }
    }

    fun applyCategoryPriceToHistory(categoryId: Long, price: Int, overwriteExisting: Boolean) {
        viewModelScope.launch {
            val updated = if (overwriteExisting) {
                dao.overwriteCategoryUnitPrice(categoryId, price.coerceAtLeast(0))
            } else {
                dao.backfillCategoryUnitPrice(categoryId, price.coerceAtLeast(0))
            }
            showMessage("已套用單價至 $updated 筆歷史紀錄")
        }
    }

    // --- Budgets ---
    fun setMonthBudget(yearMonth: YearMonth, amount: Int) {
        viewModelScope.launch {
            dao.upsertBudget(MonthlyBudgetEntity(yearMonth.toString(), amount.coerceAtLeast(0)))
            showMessage("已更新 ${yearMonth.year}年${yearMonth.monthValue}月 預算")
        }
    }

    // --- Backup / Restore / Migration ---
    fun importBackup(uri: Uri, replaceExisting: Boolean) {
        viewModelScope.launch {
            _isImporting.value = true
            _pendingExternalImportUri.value = null
            runCatching {
                BackupManager.importBackupUri(app, uri, dao, prefs, replaceExisting)
            }.onSuccess { summary ->
                _lastImportSummary.value = summary
            }.onFailure { err ->
                showMessage("匯入失敗：${err.message ?: "檔案格式不正確"}")
            }
            _isImporting.value = false
        }
    }

    fun saveBackupToUri(destUri: Uri) {
        viewModelScope.launch {
            runCatching {
                BackupManager.exportChekiLogBackupToUri(app, dao, prefs, destUri)
            }.onSuccess {
                showMessage("已成功儲存完整備份檔至手機！")
            }.onFailure { err ->
                showMessage("備份儲存失敗：${err.message}")
            }
        }
    }

    fun saveCsvToUri(destUri: Uri) {
        viewModelScope.launch {
            runCatching {
                BackupManager.exportCsvToUri(app, dao, uiState.value.settings.defaultChekiPrice, destUri)
            }.onSuccess {
                showMessage("已成功儲存 CSV 報表至手機！")
            }.onFailure { err ->
                showMessage("CSV 儲存失敗：${err.message}")
            }
        }
    }

    fun exportBackupAndShare() {
        viewModelScope.launch {
            runCatching {
                BackupManager.exportChekiLogBackup(app, dao, prefs)
            }.onSuccess { file ->
                ShareCardRenderer.shareFile(app, file, "application/zip", "分享 Cheki miLog 完整備份")
            }.onFailure { err ->
                showMessage("備份匯出失敗：${err.message}")
            }
        }
    }

    fun exportCsvAndShare() {
        viewModelScope.launch {
            runCatching {
                BackupManager.exportCsv(app, dao, uiState.value.settings.defaultChekiPrice)
            }.onSuccess { file ->
                ShareCardRenderer.shareFile(app, file, "text/csv", "分享 Cheki miLog CSV 報表")
            }.onFailure { err ->
                showMessage("CSV 匯出失敗：${err.message}")
            }
        }
    }

    // --- GitHub Auto-Update ---
    fun checkUpdateOnStartup() {
        if (startupUpdateChecked) return
        startupUpdateChecked = true
        checkForUpdates(manual = false)
    }

    fun checkForUpdates(manual: Boolean) {
        if (_updateState.value.isChecking || _updateState.value.isDownloading) return
        viewModelScope.launch {
            _updateState.value = _updateState.value.copy(isChecking = true)
            when (val res = AppUpdater.checkForUpdate()) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _updateState.value = UpdateUiState(
                        isChecking = false,
                        availableRelease = res.release
                    )
                }
                is UpdateCheckResult.UpToDate -> {
                    _updateState.value = _updateState.value.copy(isChecking = false)
                    if (manual) showMessage("目前已是最新版本！")
                }
                is UpdateCheckResult.Error -> {
                    _updateState.value = _updateState.value.copy(isChecking = false)
                    if (manual) showMessage("檢查更新失敗：${res.message}")
                }
            }
        }
    }

    fun downloadAndInstallUpdate() {
        val release = _updateState.value.availableRelease ?: return
        val existingFile = _updateState.value.downloadedApkFile
        if (existingFile != null && existingFile.exists()) {
            val launched = AppUpdater.launchApkInstaller(app, existingFile)
            _updateState.value = _updateState.value.copy(needsInstallPermissionHint = !launched)
            return
        }
        viewModelScope.launch {
            _updateState.value = _updateState.value.copy(
                isDownloading = true,
                downloadProgress = 0f,
                needsInstallPermissionHint = false
            )
            runCatching {
                AppUpdater.downloadApk(app, release) { progress ->
                    _updateState.value = _updateState.value.copy(downloadProgress = progress)
                }
            }.onSuccess { apkFile ->
                val launched = AppUpdater.launchApkInstaller(app, apkFile)
                _updateState.value = _updateState.value.copy(
                    isDownloading = false,
                    downloadProgress = 1f,
                    downloadedApkFile = apkFile,
                    needsInstallPermissionHint = !launched
                )
            }.onFailure { err ->
                _updateState.value = _updateState.value.copy(isDownloading = false, downloadProgress = 0f)
                showMessage("更新下載失敗：${err.message}")
            }
        }
    }

    fun dismissUpdateDialog() {
        if (_updateState.value.isDownloading) return
        _updateState.value = UpdateUiState()
    }

    // --- Google Account & Google Drive appDataFolder Auto-Sync ---
    private suspend fun <T> withValidDriveToken(block: suspend (String) -> T): T {
        val account = GoogleDriveSyncManager.getSignedInAccount(app)
            ?: throw IllegalStateException("請先登入 Google 帳號")
        val token = GoogleDriveSyncManager.fetchAccessToken(app, account)
        return try {
            block(token)
        } catch (e: Exception) {
            if (e.message?.contains("401") == true) {
                GoogleDriveSyncManager.invalidateToken(app, token)
                val freshToken = GoogleDriveSyncManager.fetchAccessToken(app, account)
                block(freshToken)
            } else {
                throw e
            }
        }
    }

    fun onGoogleSignInAccount(account: GoogleSignInAccount) {
        _cloudSync.value = CloudSyncUiState(
            accountEmail = account.email,
            accountName = account.displayName ?: account.email,
            accountPhotoUrl = account.photoUrl?.toString(),
            isSyncing = false,
            conflictMeta = null
        )
        syncNow(interactive = true)
    }

    fun signOutGoogle() {
        autoSyncJob?.cancel()
        GoogleDriveSyncManager.buildSignInClient(app).signOut()
        prefs.setSyncTimestamps(lastSyncedAt = 0L)
        _cloudSync.value = CloudSyncUiState()
        showMessage("已登出 Google 帳號")
    }

    fun syncOnStartup() {
        if (startupSyncChecked) return
        startupSyncChecked = true
        if (!prefs.settings.value.autoSyncEnabled) return
        if (GoogleDriveSyncManager.getSignedInAccount(app) == null) return
        syncNow(interactive = false)
    }

    private fun markLocalModifiedAndScheduleSync() {
        val now = System.currentTimeMillis()
        prefs.setSyncTimestamps(localUpdatedAt = now)
        if (!prefs.settings.value.autoSyncEnabled) return
        if (GoogleDriveSyncManager.getSignedInAccount(app) == null) return
        autoSyncJob?.cancel()
        autoSyncJob = viewModelScope.launch {
            delay(4000L)
            if (_cloudSync.value.isSyncing) return@launch
            _cloudSync.value = _cloudSync.value.copy(isSyncing = true)
            runCatching {
                withValidDriveToken { token ->
                    val ts = System.currentTimeMillis()
                    GoogleDriveSyncManager.uploadCloudSnapshot(app, dao, prefs, token, ts)
                    prefs.setSyncTimestamps(lastSyncedAt = ts, localUpdatedAt = ts)
                }
            }
            _cloudSync.value = _cloudSync.value.copy(isSyncing = false)
        }
    }

    fun syncNow(interactive: Boolean) {
        if (_cloudSync.value.isSyncing) return
        viewModelScope.launch {
            _cloudSync.value = _cloudSync.value.copy(isSyncing = true)
            runCatching {
                withValidDriveToken { token ->
                    val cloudMeta = GoogleDriveSyncManager.fetchCloudMeta(token)
                    val localRecordCount = dao.getAllRecords().size
                    val localMemberCount = dao.getAllMembers().size
                    val hasLocal = localRecordCount > 0 || localMemberCount > 0
                    val s = prefs.settings.value

                    if (cloudMeta == null) {
                        if (hasLocal) {
                            val ts = System.currentTimeMillis()
                            GoogleDriveSyncManager.uploadCloudSnapshot(app, dao, prefs, token, ts)
                            prefs.setSyncTimestamps(lastSyncedAt = ts, localUpdatedAt = ts)
                            if (interactive) showMessage("已將本機資料首次備份至 Google 雲端！")
                        } else if (interactive) {
                            showMessage("Google 雲端目前尚無備份資料")
                        }
                    } else {
                        val localHasUnsynced = s.localUpdatedAt > s.lastSyncedAt
                        val cloudIsNewer = cloudMeta.updatedAt > s.lastSyncedAt
                        when {
                            !hasLocal -> {
                                GoogleDriveSyncManager.downloadCloudSnapshot(app, dao, prefs, token, replaceExisting = true)
                                prefs.setSyncTimestamps(lastSyncedAt = cloudMeta.updatedAt, localUpdatedAt = cloudMeta.updatedAt)
                                showMessage("已從 Google 雲端自動同步您的資料！")
                            }
                            s.lastSyncedAt == 0L && hasLocal -> {
                                _cloudSync.value = _cloudSync.value.copy(conflictMeta = cloudMeta)
                            }
                            cloudIsNewer && !localHasUnsynced -> {
                                GoogleDriveSyncManager.downloadCloudSnapshot(app, dao, prefs, token, replaceExisting = true)
                                prefs.setSyncTimestamps(lastSyncedAt = cloudMeta.updatedAt, localUpdatedAt = cloudMeta.updatedAt)
                                showMessage("已從 Google 雲端自動同步最新資料！")
                            }
                            localHasUnsynced && !cloudIsNewer -> {
                                val ts = System.currentTimeMillis()
                                GoogleDriveSyncManager.uploadCloudSnapshot(app, dao, prefs, token, ts)
                                prefs.setSyncTimestamps(lastSyncedAt = ts, localUpdatedAt = ts)
                                if (interactive) showMessage("已將最新變更同步至 Google 雲端！")
                            }
                            cloudIsNewer && localHasUnsynced -> {
                                _cloudSync.value = _cloudSync.value.copy(conflictMeta = cloudMeta)
                            }
                            else -> {
                                if (interactive) showMessage("資料已是最新狀態，無需同步")
                            }
                        }
                    }
                }
            }.onFailure { err ->
                if (interactive) showMessage("Google 同步失敗：${err.message ?: "請檢查網路或重新登入"}")
            }
            _cloudSync.value = _cloudSync.value.copy(isSyncing = false)
        }
    }

    fun forceUploadToCloud() {
        if (_cloudSync.value.isSyncing) return
        viewModelScope.launch {
            _cloudSync.value = _cloudSync.value.copy(isSyncing = true)
            runCatching {
                withValidDriveToken { token ->
                    val ts = System.currentTimeMillis()
                    GoogleDriveSyncManager.uploadCloudSnapshot(app, dao, prefs, token, ts)
                    prefs.setSyncTimestamps(lastSyncedAt = ts, localUpdatedAt = ts)
                }
            }.onSuccess {
                showMessage("已強制上傳本機資料覆蓋 Google 雲端！")
            }.onFailure { err ->
                showMessage("雲端上傳失敗：${err.message}")
            }
            _cloudSync.value = _cloudSync.value.copy(isSyncing = false)
        }
    }

    fun forceDownloadFromCloud() {
        if (_cloudSync.value.isSyncing) return
        viewModelScope.launch {
            _cloudSync.value = _cloudSync.value.copy(isSyncing = true)
            runCatching {
                withValidDriveToken { token ->
                    val meta = GoogleDriveSyncManager.downloadCloudSnapshot(app, dao, prefs, token, replaceExisting = true)
                    val ts = meta?.updatedAt ?: System.currentTimeMillis()
                    prefs.setSyncTimestamps(lastSyncedAt = ts, localUpdatedAt = ts)
                }
            }.onSuccess {
                showMessage("已從 Google 雲端拉取並還原完整資料！")
            }.onFailure { err ->
                showMessage("雲端下載失敗：${err.message}")
            }
            _cloudSync.value = _cloudSync.value.copy(isSyncing = false)
        }
    }

    fun dismissSyncConflict() {
        _cloudSync.value = _cloudSync.value.copy(conflictMeta = null)
    }

    fun resolveSyncConflict(mode: String) {
        val meta = _cloudSync.value.conflictMeta ?: return
        _cloudSync.value = _cloudSync.value.copy(conflictMeta = null, isSyncing = true)
        viewModelScope.launch {
            runCatching {
                withValidDriveToken { token ->
                    when (mode) {
                        "cloud" -> {
                            GoogleDriveSyncManager.downloadCloudSnapshot(app, dao, prefs, token, replaceExisting = true)
                            prefs.setSyncTimestamps(lastSyncedAt = meta.updatedAt, localUpdatedAt = meta.updatedAt)
                            showMessage("已採用 Google 雲端資料覆蓋本機！")
                        }
                        "local" -> {
                            val ts = System.currentTimeMillis()
                            GoogleDriveSyncManager.uploadCloudSnapshot(app, dao, prefs, token, ts)
                            prefs.setSyncTimestamps(lastSyncedAt = ts, localUpdatedAt = ts)
                            showMessage("已上傳本機資料覆蓋 Google 雲端！")
                        }
                        else -> {
                            GoogleDriveSyncManager.downloadCloudSnapshot(app, dao, prefs, token, replaceExisting = false)
                            val ts = System.currentTimeMillis()
                            GoogleDriveSyncManager.uploadCloudSnapshot(app, dao, prefs, token, ts)
                            prefs.setSyncTimestamps(lastSyncedAt = ts, localUpdatedAt = ts)
                            showMessage("已合併兩邊資料並同步至 Google 雲端！")
                        }
                    }
                }
            }.onFailure { err ->
                showMessage("同步失敗：${err.message}")
            }
            _cloudSync.value = _cloudSync.value.copy(isSyncing = false)
        }
    }
}
