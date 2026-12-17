package com.chekilog.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chekilog.app.data.ChekiRecordEntity
import com.chekilog.app.data.DailyExpenseEntity
import com.chekilog.app.sync.GoogleDriveSyncManager
import com.chekilog.app.ui.ChekiViewModel
import com.chekilog.app.ui.components.FullscreenPhotoDialog
import com.chekilog.app.ui.screens.*
import com.chekilog.app.ui.theme.ChekiLogTheme
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import androidx.compose.ui.platform.LocalContext
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

private enum class MainTab(val label: String, val icon: ImageVector) {
    HOME("紀錄", Icons.Default.AutoAwesomeMosaic),
    CALENDAR("日曆", Icons.Default.CalendarMonth),
    MEMBERS("成員", Icons.Default.Groups),
    STATS("統計", Icons.Default.BarChart),
    SETTINGS("設定", Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {

    private val viewModel: ChekiViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsState()
            ChekiLogTheme(
                oshiColor = state.settings.themeColor,
                themeMode = state.settings.themeMode
            ) {
                ChekiLogRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { uri ->
                viewModel.setPendingExternalImport(uri)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChekiLogRoot(viewModel: ChekiViewModel) {
    val state by viewModel.uiState.collectAsState()
    var currentTab by remember { mutableStateOf(MainTab.HOME) }
    var showRecordEditor by remember { mutableStateOf(false) }
    var editingRecord by remember { mutableStateOf<ChekiRecordEntity?>(null) }
    var editorInitialDate by remember { mutableStateOf(LocalDate.now()) }
    var editorInitialMemberId by remember { mutableStateOf<Long?>(null) }
    var showExpenseEditor by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<DailyExpenseEntity?>(null) }
    var expenseInitialDate by remember { mutableStateOf(LocalDate.now()) }
    var expenseInitialTitle by remember { mutableStateOf("門票") }
    var expenseInitialAmount by remember { mutableStateOf(0) }
    var previewPhotoPath by remember { mutableStateOf<String?>(null) }
    var pendingReplaceFlag by remember { mutableStateOf(true) }

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.checkUpdateOnStartup()
        viewModel.syncOnStartup()
    }

    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(ApiException::class.java)
            if (account != null) {
                viewModel.onGoogleSignInAccount(account)
            }
        } catch (e: ApiException) {
            viewModel.showMessage("Google 登入未完成 (代碼 ${e.statusCode})，請確認已完成 Google Cloud OAuth 設定")
        }
    }

    fun launchGoogleSignIn() {
        val intent = GoogleDriveSyncManager.buildSignInClient(context).signInIntent
        googleSignInLauncher.launch(intent)
    }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    val importFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importBackup(uri, replaceExisting = pendingReplaceFlag)
        }
    }

    val saveZipBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.saveBackupToUri(uri)
        }
    }

    val saveCsvBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            viewModel.saveCsvToUri(uri)
        }
    }

    fun launchImportPicker(replace: Boolean) {
        pendingReplaceFlag = replace
        importFilePicker.launch(arrayOf("*/*"))
    }

    fun launchSaveZipBackup() {
        val stamp = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"))
        saveZipBackupLauncher.launch("Cheki_miLog_backup_$stamp.zip")
    }

    fun launchSaveCsvBackup() {
        val stamp = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"))
        saveCsvBackupLauncher.launch("Cheki_miLog_records_$stamp.csv")
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            Icons.Default.PhotoCamera,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = when (currentTab) {
                                MainTab.HOME -> "Cheki miLog"
                                MainTab.CALENDAR -> "推し活日曆"
                                MainTab.MEMBERS -> "成員與團體"
                                MainTab.STATS -> "統計、花費與分享"
                                MainTab.SETTINGS -> "設定與備份"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (state.cloudSync.isSignedIn) {
                                viewModel.syncNow(interactive = true)
                            } else {
                                currentTab = MainTab.SETTINGS
                            }
                        }
                    ) {
                        if (state.cloudSync.isSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = if (state.cloudSync.isSignedIn) Icons.Default.CloudDone else Icons.Default.CloudOff,
                                contentDescription = "Google 同步",
                                tint = if (state.cloudSync.isSignedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (currentTab == MainTab.HOME || currentTab == MainTab.CALENDAR) {
                FloatingActionButton(
                    onClick = {
                        editingRecord = null
                        editorInitialDate = LocalDate.now()
                        editorInitialMemberId = null
                        showRecordEditor = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(Icons.Default.Add, contentDescription = "新增紀錄")
                }
            }
        },
        bottomBar = {
            NavigationBar {
                MainTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentTab == tab,
                        onClick = { currentTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (currentTab) {
                MainTab.HOME -> HomeScreen(
                    state = state,
                    onAddRecord = {
                        editingRecord = null
                        editorInitialMemberId = null
                        editorInitialDate = LocalDate.now()
                        showRecordEditor = true
                    },
                    onEditRecord = { rec ->
                        editingRecord = rec
                        showRecordEditor = true
                    },
                    onAddExpense = {
                        editingExpense = null
                        expenseInitialDate = LocalDate.now()
                        expenseInitialTitle = "門票"
                        expenseInitialAmount = 0
                        showExpenseEditor = true
                    },
                    onEditExpense = { exp ->
                        editingExpense = exp
                        expenseInitialDate = LocalDate.ofEpochDay(exp.dateEpochDay)
                        expenseInitialTitle = exp.title
                        expenseInitialAmount = exp.amount
                        showExpenseEditor = true
                    },
                    onPhotoClick = { previewPhotoPath = it },
                    onQuickImportClick = { launchImportPicker(replace = true) }
                )

                MainTab.CALENDAR -> CalendarScreen(
                    state = state,
                    onEditRecord = { rec ->
                        editingRecord = rec
                        showRecordEditor = true
                    },
                    onAddExpenseForDate = { d ->
                        editingExpense = null
                        expenseInitialDate = d
                        expenseInitialTitle = "門票"
                        expenseInitialAmount = 0
                        showExpenseEditor = true
                    },
                    onAddDrinkForDate = { d ->
                        editingExpense = null
                        expenseInitialDate = d
                        expenseInitialTitle = "Drink收費"
                        expenseInitialAmount = 20
                        showExpenseEditor = true
                    },
                    onEditExpense = { exp ->
                        editingExpense = exp
                        expenseInitialDate = LocalDate.ofEpochDay(exp.dateEpochDay)
                        expenseInitialTitle = exp.title
                        expenseInitialAmount = exp.amount
                        showExpenseEditor = true
                    },
                    onPhotoClick = { previewPhotoPath = it }
                )

                MainTab.MEMBERS -> MembersScreen(
                    state = state,
                    viewModel = viewModel,
                    onAddRecordForMember = { mid ->
                        editingRecord = null
                        editorInitialDate = LocalDate.now()
                        editorInitialMemberId = mid
                        showRecordEditor = true
                    }
                )

                MainTab.STATS -> StatsScreen(
                    state = state,
                    viewModel = viewModel
                )

                MainTab.SETTINGS -> SettingsScreen(
                    state = state,
                    viewModel = viewModel,
                    onPickImportFile = { replace -> launchImportPicker(replace) },
                    onSaveZipBackup = { launchSaveZipBackup() },
                    onSaveCsvBackup = { launchSaveCsvBackup() },
                    onGoogleSignIn = { launchGoogleSignIn() }
                )
            }
        }
    }

    // Record Add / Edit Modal Bottom Sheet
    if (showRecordEditor) {
        RecordEditorDialog(
            state = state,
            editingRecord = editingRecord,
            initialDate = editorInitialDate,
            initialMemberId = editorInitialMemberId,
            onDismiss = {
                showRecordEditor = false
                editingRecord = null
            },
            onDelete = { rec ->
                viewModel.deleteRecord(rec)
                showRecordEditor = false
                editingRecord = null
            },
            onDeleteEvent = { ev ->
                viewModel.deleteEvent(ev)
            },
            onSave = { date, memberId, count, unitPrice, extraCost, catId, eventName, hallName, memo, photos ->
                viewModel.saveRecord(
                    existingId = editingRecord?.id,
                    date = date,
                    memberId = memberId,
                    count = count,
                    unitPrice = unitPrice,
                    extraCost = extraCost,
                    categoryId = catId,
                    eventName = eventName,
                    hallName = hallName,
                    memo = memo,
                    photoPaths = photos
                )
                showRecordEditor = false
                editingRecord = null
            }
        )
    }

    // Daily Ticket / Transfer Receipt Add / Edit Modal Bottom Sheet
    if (showExpenseEditor) {
        DailyExpenseEditorDialog(
            state = state,
            editingExpense = editingExpense,
            initialDate = expenseInitialDate,
            initialTitle = expenseInitialTitle,
            initialAmount = expenseInitialAmount,
            onDismiss = {
                showExpenseEditor = false
                editingExpense = null
            },
            onDelete = { exp ->
                viewModel.deleteDailyExpense(exp)
                showExpenseEditor = false
                editingExpense = null
            },
            onPhotoClick = { previewPhotoPath = it },
            onSave = { date, title, amount, receiptPaths, note ->
                viewModel.saveDailyExpense(
                    existingId = editingExpense?.id,
                    date = date,
                    title = title,
                    amount = amount,
                    receiptPaths = receiptPaths,
                    note = note
                )
                showExpenseEditor = false
                editingExpense = null
            }
        )
    }

    // Fullscreen Photo Viewer
    previewPhotoPath?.let { path ->
        FullscreenPhotoDialog(imagePath = path, onDismiss = { previewPhotoPath = null })
    }

    // External .chekiroku intent confirmation dialog
    state.pendingExternalImportUri?.let { extUri ->
        AlertDialog(
            onDismissRequest = { viewModel.setPendingExternalImport(null) },
            icon = { Icon(Icons.Default.CloudDownload, contentDescription = null) },
            title = { Text("匯入外部備份檔案？") },
            text = {
                Text("偵測到您透過檔案開啟了備份檔。請選擇要「覆蓋匯入」或「增量合併」到目前的紀錄中：")
            },
            confirmButton = {
                Button(onClick = { viewModel.importBackup(extUri, replaceExisting = true) }) {
                    Text("覆蓋匯入")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { viewModel.importBackup(extUri, replaceExisting = false) }) {
                        Text("增量合併")
                    }
                    TextButton(onClick = { viewModel.setPendingExternalImport(null) }) {
                        Text("取消")
                    }
                }
            }
        )
    }

    // Import progress dialog
    if (state.isImporting) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("正在轉移紀錄與照片...") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator()
                    Text("正在解析資料庫並複製成員頭像與照片，請稍候。")
                }
            },
            confirmButton = {}
        )
    }

    // Import result summary dialog
    state.lastImportSummary?.let { summary ->
        AlertDialog(
            onDismissRequest = { viewModel.clearImportSummary() },
            icon = { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("紀錄轉移成功！") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("來源格式：${summary.sourceFormat}", fontWeight = FontWeight.SemiBold)
                    HorizontalDivider()
                    Text("• 匯入拍立得紀錄：${summary.recordCount} 筆")
                    Text("• 匯入成員：${summary.memberCount} 位")
                    Text("• 匯入團體：${summary.groupCount} 組")
                    Text("• 匯入分類：${summary.categoryCount} 種")
                    Text("• 匯入頭像與照片：${summary.imageCount} 張")
                    if (summary.samePersonGroupCount > 0) {
                        Text("• 同一人合併設定：${summary.samePersonGroupCount} 組")
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "小提示：若匯入的舊紀錄未包含單張價錢，系統會自動套用「設定 → 預設 Cheki 單張價錢」為您計算累積花費！",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.clearImportSummary() }) { Text("開始使用") }
            }
        )
    }

    // GitHub Auto-Update Dialog
    val updateState = state.updateState
    updateState.availableRelease?.let { release ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissUpdateDialog() },
            icon = {
                Icon(
                    Icons.Default.SystemUpdate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("發現新版本 ${release.tagName}！") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "目前版本：v${BuildConfig.VERSION_NAME} → 最新版本：${release.tagName}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    if (release.apkSizeBytes > 0) {
                        val sizeMb = release.apkSizeBytes / (1024.0 * 1024.0)
                        Text(
                            text = String.format("安裝檔大小：%.1f MB", sizeMb),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider()
                    Text(
                        text = release.releaseNotes,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (updateState.isDownloading) {
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { updateState.downloadProgress },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "正在下載更新檔... ${(updateState.downloadProgress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (updateState.needsInstallPermissionHint) {
                        Text(
                            text = "已下載完成！請先在系統設定開啟「允許安裝未知應用程式」，返回後點擊下方「立即安裝」即可完成更新。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !updateState.isDownloading,
                    onClick = { viewModel.downloadAndInstallUpdate() }
                ) {
                    Text(
                        when {
                            updateState.isDownloading -> "下載中..."
                            updateState.downloadedApkFile != null -> "立即安裝"
                            else -> "下載並安裝"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                if (!updateState.isDownloading) {
                    TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
                        Text("稍後再說")
                    }
                }
            }
        )
    }

    // Google Drive Cloud Sync Conflict Dialog
    state.cloudSync.conflictMeta?.let { meta ->
        val timeFmt = remember { SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()) }
        AlertDialog(
            onDismissRequest = { viewModel.dismissSyncConflict() },
            icon = { Icon(Icons.Default.CloudSync, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("偵測到本機與 Google 雲端皆有資料") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Google 雲端：${meta.recordCount} 筆紀錄 · ${meta.memberCount} 位成員（來源：${meta.device}，${timeFmt.format(Date(meta.updatedAt))}）",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "目前手機：${state.records.size} 筆紀錄 · ${state.members.size} 位成員",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = { viewModel.resolveSyncConflict("cloud") },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("下載雲端資料（覆蓋本機）") }
                    FilledTonalButton(
                        onClick = { viewModel.resolveSyncConflict("merge") },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("合併兩邊資料並同步（不遺失）") }
                    OutlinedButton(
                        onClick = { viewModel.resolveSyncConflict("local") },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("上傳本機資料（覆蓋雲端）") }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { viewModel.dismissSyncConflict() }) { Text("稍後決定") }
            }
        )
    }
}
