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
import com.chekilog.app.data.GroupEntity
import com.chekilog.app.data.MemberEntity
import com.chekilog.app.data.OshiColorOption
import com.chekilog.app.ui.ChekiUiState
import com.chekilog.app.ui.ChekiViewModel
import com.chekilog.app.ui.components.FormatUtils
import com.chekilog.app.ui.components.MemberAvatar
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
    var showDefaultBudgetDialog by remember { mutableStateOf(false) }
    var showDefaultPriceDialog by remember { mutableStateOf(false) }
    var showAddHallDialog by remember { mutableStateOf(false) }
    var showHideMemberPicker by remember { mutableStateOf(false) }
    var expandHiddenList by remember { mutableStateOf(false) }

    val hiddenMembers = remember(state.members) {
        state.members.filter { it.isHidden }.sortedBy { it.name.lowercase() }
    }
    val visibleMembers = remember(state.members) {
        state.members.filter { !it.isHidden }
    }
    val countByMember = remember(state.records) {
        state.records.groupBy { it.memberId }.mapValues { (_, list) -> list.sumOf { it.count } }
    }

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

        // 1. Oshi Theme Color & Light/Dark Mode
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
                    "點擊切換手機主畫面的 Chekmilog 應援色圖示（切換後部分手機桌面需數秒更新圖示）。",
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

        // 3. Currency, Default Cheki Price (HK$70), & Default Monthly Budget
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

        // 5. Hidden / Archived Idols Management (Blacklist)
        item {
            SettingsCard(title = "典藏／隱藏成員管理（黑名單）", icon = Icons.Default.VisibilityOff) {
                Text(
                    "手動選擇特定成員進行典藏隱藏。隱藏後她的頭像與紀錄不會出現在首頁、日曆、成員清單、統計排行與分享圖卡中，但總 Cheki 張數與總花費不會扣掉。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))

                FilledTonalButton(
                    onClick = { showHideMemberPicker = true },
                    enabled = visibleMembers.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.PersonOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("選擇要隱藏的成員", fontWeight = FontWeight.Bold)
                }

                if (hiddenMembers.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { expandHiddenList = !expandHiddenList }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "已典藏隱藏 ${hiddenMembers.size} 位成員（點擊${if (expandHiddenList) "收起" else "管理／恢復"}）",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Icon(
                                imageVector = if (expandHiddenList) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (expandHiddenList) {
                        Spacer(Modifier.height(8.dp))
                        hiddenMembers.forEach { member ->
                            val groupName = member.groupId?.let { state.groupMap[it]?.name }.orEmpty()
                            val cnt = countByMember[member.id] ?: 0
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MemberAvatar(member = member, size = 38.dp, borderWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(member.name, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = buildString {
                                            if (groupName.isNotBlank()) append("$groupName · ")
                                            append("${FormatUtils.number(cnt)} 張")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = { viewModel.setMemberHidden(member, false) }) {
                                    Text("恢復顯示", fontWeight = FontWeight.Bold)
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        if (hiddenMembers.size > 1) {
                            Spacer(Modifier.height(6.dp))
                            TextButton(
                                onClick = {
                                    viewModel.setMembersHidden(hiddenMembers.map { it.id }.toSet(), false)
                                    expandHiddenList = false
                                },
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Text("全部恢復顯示")
                            }
                        }
                    }
                } else {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "目前沒有隱藏任何成員",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 6. Dedicated Local Backup & Restore (Moved near bottom!)
        item {
            SettingsCard(title = "資料備份與還原（支援重新匯入）", icon = Icons.Default.Backup) {
                Text(
                    "可一鍵將全部紀錄、成員頭像、拍立得照片與個人設定存成 .zip 備份檔到手機（或雲端硬碟），日後換機或重裝即可直接選檔完整還原！也支援直接重新匯入 .csv 報表與舊版拍立得備份檔。",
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

        // 6.5 Related App: HK地下偶像時間表
        item {
            SettingsCard(title = "相關推薦 App", icon = Icons.Default.EventNote) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "HK地下偶像時間表",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "查詢香港地下偶像 Live 活動、演出時間表與場地資訊",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "hkidolevent.vercel.app",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Button(
                        onClick = {
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://hkidolevent.vercel.app/"))
                                context.startActivity(intent)
                            }
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("開啟", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 7. About, Auto-Update & Author Info (milo / IG: milo.160)
        item {
            SettingsCard(title = "關於 Chekmilog 與更新", icon = Icons.Default.Info) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Chekmilog v${BuildConfig.VERSION_NAME}",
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
                    "純本地離線儲存 · 無廣告 · 支援本機 .zip / .csv 備份還原與舊紀錄匯入",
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

    // Multi-select Picker to Hide / Archive Members
    if (showHideMemberPicker) {
        HiddenMemberPickerDialog(
            members = visibleMembers,
            groupMap = state.groupMap,
            countByMember = countByMember,
            onDismiss = { showHideMemberPicker = false },
            onConfirm = { ids ->
                viewModel.setMembersHidden(ids, true)
                showHideMemberPicker = false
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
private fun HiddenMemberPickerDialog(
    members: List<MemberEntity>,
    groupMap: Map<Long, GroupEntity>,
    countByMember: Map<Long, Int>,
    onDismiss: () -> Unit,
    onConfirm: (Set<Long>) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val selectedIds = remember { mutableStateListOf<Long>() }
    val sorted = remember(members, countByMember) {
        members.sortedWith(
            compareByDescending<MemberEntity> { countByMember[it.id] ?: 0 }
                .thenBy { it.name.lowercase() }
        )
    }
    val filtered = remember(sorted, query, groupMap) {
        if (query.isBlank()) sorted
        else sorted.filter { m ->
            m.name.contains(query, ignoreCase = true) ||
                (m.groupId?.let { groupMap[it]?.name }?.contains(query, ignoreCase = true) == true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("選擇要典藏隱藏的成員") },
        text = {
            Column(modifier = Modifier.heightIn(max = 420.dp)) {
                Text(
                    "勾選的成員將從所有可見畫面隱藏，總 Cheki 張數與花費不會扣掉。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜尋成員或團體...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(filtered, key = { it.id }) { m ->
                        val checked = m.id in selectedIds
                        val groupName = m.groupId?.let { groupMap[it]?.name }.orEmpty()
                        val cnt = countByMember[m.id] ?: 0
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    if (checked) selectedIds.remove(m.id) else selectedIds.add(m.id)
                                }
                                .padding(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    if (checked) selectedIds.remove(m.id) else selectedIds.add(m.id)
                                }
                            )
                            MemberAvatar(member = m, size = 36.dp, borderWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(m.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = buildString {
                                        if (groupName.isNotBlank()) append("$groupName · ")
                                        append("${FormatUtils.number(cnt)} 張")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selectedIds.isNotEmpty(),
                onClick = { onConfirm(selectedIds.toSet()) }
            ) {
                Text("確認隱藏 (${selectedIds.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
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
