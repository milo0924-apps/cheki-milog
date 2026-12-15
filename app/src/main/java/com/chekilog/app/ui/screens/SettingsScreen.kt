package com.chekilog.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.chekilog.app.BuildConfig
import com.chekilog.app.data.CategoryEntity
import com.chekilog.app.data.OshiColorOption
import com.chekilog.app.ui.ChekiUiState
import com.chekilog.app.ui.ChekiViewModel
import com.chekilog.app.ui.components.FormatUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    state: ChekiUiState,
    viewModel: ChekiViewModel,
    onPickImportFile: (replaceExisting: Boolean) -> Unit,
    onSaveZipBackup: () -> Unit,
    onSaveCsvBackup: () -> Unit,
    onGoogleSignIn: () -> Unit
) {
    val context = LocalContext.current
    var editingCategory by remember { mutableStateOf<CategoryEntity?>(null) }
    var showCreateCategory by remember { mutableStateOf(false) }
    var showDefaultBudgetDialog by remember { mutableStateOf(false) }
    var showDefaultPriceDialog by remember { mutableStateOf(false) }
    var showAddHallDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 0. Google Account & Google Drive Auto-Sync Section
        item {
            val cloud = state.cloudSync
            val timeFmt = remember { SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()) }
            SettingsCard(title = "Google 帳號自動同步（Google Drive）", icon = Icons.Default.CloudSync) {
                Text(
                    "登入 Google 帳號後，自動將全部紀錄、頭像、照片與設定加密儲存在您個人的 Google Drive 隱藏專屬空間，與網頁版（cheki-milog.vercel.app）自動雙向同步，終身免費！",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                if (!cloud.isSignedIn) {
                    Button(
                        onClick = onGoogleSignIn,
                        enabled = !cloud.isSyncing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Cloud, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("以 Google 帳號登入並開啟自動同步", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cloud.accountName ?: "Google 使用者", fontWeight = FontWeight.Bold)
                                Text(
                                    cloud.accountEmail.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (state.settings.lastSyncedAt > 0L) {
                                        "上次同步：${timeFmt.format(Date(state.settings.lastSyncedAt))}"
                                    } else "尚未同步",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            TextButton(onClick = { viewModel.signOutGoogle() }) {
                                Text("登出", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("每次變更後自動背景同步", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Switch(
                            checked = state.settings.autoSyncEnabled,
                            onCheckedChange = { viewModel.prefs.setAutoSyncEnabled(it) }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.syncNow(interactive = true) },
                            enabled = !cloud.isSyncing,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (cloud.isSyncing) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            } else {
                                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(4.dp))
                            Text("立即同步", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = { viewModel.forceUploadToCloud() },
                            enabled = !cloud.isSyncing,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("上傳覆蓋")
                        }
                        OutlinedButton(
                            onClick = { viewModel.forceDownloadFromCloud() },
                            enabled = !cloud.isSyncing,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("雲端還原")
                        }
                    }
                }
            }
        }

        // 1. Dedicated Local Backup & Restore (ZIP + CSV + Chekiroku!)
        item {
            SettingsCard(title = "資料備份與還原（支援重新匯入）", icon = Icons.Default.Backup) {
                Text(
                    "可一鍵將全部紀錄、成員頭像、拍立得照片與個人設定存成 .zip 備份檔到手機（或雲端硬碟），日後換機或重裝即可直接選檔完整還原！也支援直接重新匯入 .csv 報表與 Chekiroku 的 .chekiroku 備份檔。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))

                // Primary: Save full ZIP backup directly to phone storage
                Button(
                    onClick = onSaveZipBackup,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("建立完整備份並儲存到手機 (.zip)", fontWeight = FontWeight.Bold)
                }

                Spacer(Modifier.height(8.dp))

                // Restore / Re-import (.zip / .csv / .chekiroku)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { onPickImportFile(true) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("還原備份（覆蓋）", fontWeight = FontWeight.Bold)
                    }
                    FilledTonalButton(
                        onClick = { onPickImportFile(false) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.MergeType, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("匯入合併", fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Secondary: Save CSV to phone / Share ZIP
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onSaveCsvBackup,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("儲存 CSV 到手機")
                    }
                    OutlinedButton(
                        onClick = { viewModel.exportBackupAndShare() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("分享備份檔")
                    }
                }
            }
        }

        // 2. Oshi Theme Color & Light/Dark Mode
        item {
            SettingsCard(title = "應援色主題與顯示模式", icon = Icons.Default.Palette) {
                Text("選擇應援色主題", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(OshiColorOption.entries) { opt ->
                        val selected = state.settings.themeColor == opt
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable { viewModel.prefs.setThemeColor(opt) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(opt.primaryColor)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Gray.copy(alpha = 0.3f),
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = null,
                                        tint = if (opt == OshiColorOption.YELLOW) Color.Black else Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(opt.label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("深色／淺色模式", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    listOf("跟隨系統", "淺色模式", "深色模式").forEachIndexed { idx, label ->
                        SegmentedButton(
                            selected = state.settings.themeMode == idx,
                            onClick = { viewModel.prefs.setThemeMode(idx) },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = 3),
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        // 3. Dynamic App Launcher Icon Switcher (9 Oshi Colors!)
        item {
            SettingsCard(title = "應援色 App 桌面圖示", icon = Icons.Default.Apps) {
                Text(
                    "點擊切換手機主畫面的 Cheki miLog 應援色圖示（切換後部分手機桌面需數秒更新圖示）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(OshiColorOption.entries) { opt ->
                        val selected = state.settings.appIconColor == opt
                        val iconBg = when (opt) {
                            OshiColorOption.WHITE -> Color.White
                            OshiColorOption.YELLOW -> Color(0xFFFACC15)
                            else -> opt.primaryColor
                        }
                        val iconFg = when (opt) {
                            OshiColorOption.WHITE, OshiColorOption.YELLOW -> Color(0xFF18181B)
                            else -> Color.White
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable {
                                viewModel.prefs.setAppIcon(opt)
                                viewModel.showMessage("已切換桌面圖示為「${opt.label}」")
                            }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(iconBg)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.35f),
                                        shape = RoundedCornerShape(14.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.PhotoCamera,
                                    contentDescription = opt.label,
                                    tint = iconFg,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                opt.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // 4. Categories & Batch Historical Unit Price Backfill
        item {
            SettingsCard(title = "分類與歷史單價套用", icon = Icons.Default.Category) {
                Text(
                    "設定各分類的預設單價，新增紀錄時會自動帶入；也可以一鍵將單價套用到尚未填寫金額的 Chekiroku 歷史紀錄。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                state.categories.forEach { cat ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { editingCategory = cat }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(cat.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = if (cat.defaultUnitPrice > 0) {
                                    "預設單價：${FormatUtils.money(cat.defaultUnitPrice, state.settings.currencySymbol)} / 張"
                                } else "未設定預設單價",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(Icons.Default.Edit, contentDescription = "編輯", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(
                    onClick = { showCreateCategory = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("新增分類（如 宿題、手機合照）")
                }
            }
        }

        // 5. Currency, Default Cheki Price (HK$70), & Default Monthly Budget
        item {
            SettingsCard(title = "花費幣別、預設單價與月預算", icon = Icons.Default.Savings) {
                Text("顯示幣別", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("HK$", "NT$", "¥", "$").forEach { sym ->
                        FilterChip(
                            selected = state.settings.currencySymbol == sym,
                            onClick = { viewModel.prefs.setCurrencySymbol(sym) },
                            label = { Text(sym) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showDefaultPriceDialog = true }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("預設 Cheki 單張價錢", fontWeight = FontWeight.SemiBold)
                        Text(
                            "${FormatUtils.money(state.settings.defaultChekiPrice, state.settings.currencySymbol)} / 張（未設專屬價或當日獨立價時自動套用）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showDefaultBudgetDialog = true }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("每月預設預算", fontWeight = FontWeight.SemiBold)
                        Text(
                            FormatUtils.money(state.settings.defaultMonthlyBudget, state.settings.currencySymbol),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null)
                }
            }
        }

        // 5.5 Saved LiveHouse / Venues Management
        item {
            SettingsCard(title = "常用 LiveHouse / 場地清單", icon = Icons.Default.LocationOn) {
                Text(
                    "每次紀錄時輸入的 LiveHouse 都會自動記在這裡，方便下次一鍵點選，不需重複打字。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                if (state.halls.isEmpty()) {
                    Text(
                        "尚未儲存任何場地",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else {
                    state.halls.forEach { hall ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(hall.name, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            IconButton(onClick = { viewModel.deleteHall(hall) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "刪除場地", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(
                    onClick = { showAddHallDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.AddLocationAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("預先新增常用 LiveHouse")
                }
            }
        }

        // 6. About, Auto-Update & Author Info (milo / IG: milo.160)
        item {
            SettingsCard(title = "關於 Cheki miLog 與更新", icon = Icons.Default.Info) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Cheki miLog v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "啟動時會自動檢測 GitHub 新版本",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        enabled = !state.updateState.isChecking && !state.updateState.isDownloading,
                        onClick = { viewModel.checkForUpdates(manual = true) },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (state.updateState.isChecking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("檢查中")
                        } else {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("檢查更新")
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "純本地離線儲存 · 無廣告 · 支援本機 .zip / .csv 備份還原與 Chekiroku (.chekiroku) 紀錄轉移",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "作者：milo",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "IG : milo.160",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com/milo.160/"))
                                context.startActivity(intent)
                            }
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("開啟 IG")
                    }
                }
            }
        }
    }

    // Category Editor + Batch Backfill Dialog
    if (showCreateCategory || editingCategory != null) {
        val cat = editingCategory
        var name by remember { mutableStateOf(cat?.name.orEmpty()) }
        var priceText by remember { mutableStateOf(if ((cat?.defaultUnitPrice ?: 0) > 0) cat!!.defaultUnitPrice.toString() else "") }
        AlertDialog(
            onDismissRequest = {
                showCreateCategory = false
                editingCategory = null
            },
            title = { Text(if (cat != null) "編輯分類與歷史單價" else "新增分類") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("分類名稱") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it.filter { c -> c.isDigit() } },
                        label = { Text("預設單張價格 (${state.settings.currencySymbol})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (cat != null) {
                        val parsedPrice = priceText.toIntOrNull() ?: 0
                        if (parsedPrice > 0) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.saveCategory(name, parsedPrice, cat)
                                    viewModel.applyCategoryPriceToHistory(cat.id, parsedPrice, overwriteExisting = false)
                                    editingCategory = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("套用 ${state.settings.currencySymbol}$parsedPrice 至所有「未填價」舊紀錄")
                            }
                            TextButton(
                                onClick = {
                                    viewModel.saveCategory(name, parsedPrice, cat)
                                    viewModel.applyCategoryPriceToHistory(cat.id, parsedPrice, overwriteExisting = true)
                                    editingCategory = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("覆寫此分類「全部」歷史紀錄單價")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        viewModel.saveCategory(name, priceText.toIntOrNull() ?: 0, cat)
                        showCreateCategory = false
                        editingCategory = null
                    }
                ) { Text("儲存") }
            },
            dismissButton = {
                Row {
                    if (cat != null && state.categories.size > 1) {
                        TextButton(onClick = {
                            viewModel.deleteCategory(cat)
                            editingCategory = null
                        }) { Text("刪除", color = MaterialTheme.colorScheme.error) }
                    }
                    TextButton(onClick = {
                        showCreateCategory = false
                        editingCategory = null
                    }) { Text("取消") }
                }
            }
        )
    }

    if (showDefaultPriceDialog) {
        var text by remember { mutableStateOf(state.settings.defaultChekiPrice.toString()) }
        AlertDialog(
            onDismissRequest = { showDefaultPriceDialog = false },
            title = { Text("設定預設 Cheki 單張價錢") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { c -> c.isDigit() } },
                    label = { Text("每張預設價錢 (${state.settings.currencySymbol})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.prefs.setDefaultChekiPrice(text.toIntOrNull() ?: 70)
                    showDefaultPriceDialog = false
                }) { Text("儲存") }
            },
            dismissButton = {
                TextButton(onClick = { showDefaultPriceDialog = false }) { Text("取消") }
            }
        )
    }

    if (showAddHallDialog) {
        var hallText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddHallDialog = false },
            title = { Text("新增常用 LiveHouse / 場地") },
            text = {
                OutlinedTextField(
                    value = hallText,
                    onValueChange = { hallText = it },
                    label = { Text("場地名稱") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(enabled = hallText.isNotBlank(), onClick = {
                    viewModel.saveHall(hallText)
                    showAddHallDialog = false
                }) { Text("新增") }
            },
            dismissButton = {
                TextButton(onClick = { showAddHallDialog = false }) { Text("取消") }
            }
        )
    }

    if (showDefaultBudgetDialog) {
        var text by remember { mutableStateOf(state.settings.defaultMonthlyBudget.toString()) }
        AlertDialog(
            onDismissRequest = { showDefaultBudgetDialog = false },
            title = { Text("設定每月預設預算") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { c -> c.isDigit() } },
                    label = { Text("每月預算 (${state.settings.currencySymbol})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.prefs.setDefaultMonthlyBudget(text.toIntOrNull() ?: 0)
                    showDefaultBudgetDialog = false
                }) { Text("儲存") }
            },
            dismissButton = {
                TextButton(onClick = { showDefaultBudgetDialog = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}
