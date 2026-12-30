package com.chekilog.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chekilog.app.data.ChekiRecordEntity
import com.chekilog.app.data.DailyExpenseEntity
import com.chekilog.app.data.GroupEntity
import com.chekilog.app.data.MemberEntity
import com.chekilog.app.ui.ChekiUiState
import com.chekilog.app.ui.components.DailyExpenseCard
import com.chekilog.app.ui.components.FormatUtils
import com.chekilog.app.ui.components.MemberAvatar
import com.chekilog.app.ui.components.RecordCard
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun HomeScreen(
    state: ChekiUiState,
    onAddRecord: () -> Unit,
    onEditRecord: (ChekiRecordEntity) -> Unit,
    onAddExpense: () -> Unit,
    onEditExpense: (DailyExpenseEntity) -> Unit,
    onPhotoClick: (String) -> Unit,
    onQuickImportClick: () -> Unit
) {
    var selectedMemberId by remember { mutableStateOf<Long?>(null) }
    var showMemberFilterDialog by remember { mutableStateOf(false) }
    var selectedCategoryId by remember { mutableStateOf<Long?>(null) }

    val nowYm = remember { YearMonth.now() }
    val monthStart = remember(nowYm) { nowYm.atDay(1).toEpochDay() }
    val monthEnd = remember(nowYm) { nowYm.atEndOfMonth().toEpochDay() }
    val todayEpochDay = remember { LocalDate.now().toEpochDay() }

    val monthRecords = remember(state.records, monthStart, monthEnd) {
        state.records.filter { it.dateEpochDay in monthStart..monthEnd }
    }
    val monthExpenses = remember(state.dailyExpenses, monthStart, monthEnd) {
        state.dailyExpenses.filter { it.dateEpochDay in monthStart..monthEnd }
    }
    val monthCount = remember(monthRecords) { monthRecords.sumOf { it.count } }
    val monthTicketCost = remember(monthExpenses) { monthExpenses.sumOf { it.amount } }
    val monthCost = remember(monthRecords, monthTicketCost, state.members, state.categories, state.settings.defaultChekiPrice) {
        monthRecords.sumOf { state.effectiveTotalCost(it) } + monthTicketCost
    }
    val monthBudget = state.budgetForMonth(nowYm)
    val totalCount = remember(state.records) { state.records.sumOf { it.count } }
    val totalDays = remember(state.records, state.memberMap) {
        state.records
            .asSequence()
            .filter { rec ->
                rec.count > 0 && rec.dateEpochDay > 0L && state.memberMap[rec.memberId]?.isHidden == false
            }
            .map { it.dateEpochDay }
            .toSet()
            .size
    }
    val visibleMembers = remember(state.members) { state.members.filter { !it.isHidden } }
    val visibleMemberCount = visibleMembers.size

    val countByMember = remember(state.records) {
        state.records.groupBy { it.memberId }.mapValues { (_, list) -> list.sumOf { it.count } }
    }
    val sortedFilterMembers = remember(visibleMembers, countByMember) {
        visibleMembers.sortedWith(
            compareByDescending<MemberEntity> { countByMember[it.id] ?: 0 }
                .thenBy { it.sortOrder }
                .thenBy { it.name.lowercase() }
        )
    }

    // Clear selected member if it became hidden or deleted
    LaunchedEffect(selectedMemberId, state.memberMap) {
        val sel = selectedMemberId?.let { state.memberMap[it] }
        if (selectedMemberId != null && (sel == null || sel.isHidden)) {
            selectedMemberId = null
        }
    }

    val selectedMember = selectedMemberId?.let { state.memberMap[it] }

    val filteredRecords = remember(state.records, selectedMemberId, selectedCategoryId, state.memberMap) {
        state.records.filter { rec ->
            val m = state.memberMap[rec.memberId]
            if (m?.isHidden == true) return@filter false
            if (selectedMemberId != null && rec.memberId != selectedMemberId) return@filter false
            if (selectedCategoryId != null && rec.categoryId != selectedCategoryId) return@filter false
            true
        }
    }

    val filteredExpenses = remember(state.dailyExpenses, selectedMemberId, selectedCategoryId) {
        if (selectedMemberId != null || selectedCategoryId != null) emptyList()
        else state.dailyExpenses
    }

    val recordsByDay = remember(filteredRecords) {
        filteredRecords.groupBy { it.dateEpochDay }
            .mapValues { (_, recs) ->
                recs.sortedWith(compareByDescending<ChekiRecordEntity> { it.count }.thenByDescending { it.id })
            }
    }
    val expensesByDay = remember(filteredExpenses) {
        filteredExpenses.groupBy { it.dateEpochDay }
            .mapValues { (_, exps) -> exps.sortedByDescending { it.id } }
    }
    val allDates = remember(recordsByDay, expensesByDay) {
        (recordsByDay.keys + expensesByDay.keys).sortedDescending()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero Summary Card
        item {
            val primary = MaterialTheme.colorScheme.primary
            val secondary = MaterialTheme.colorScheme.secondary
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(primary, secondary)))
                    .padding(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "${nowYm.year}年 ${nowYm.monthValue}月 推し活總覽",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White.copy(alpha = 0.88f)
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${FormatUtils.number(monthCount)} 張",
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "累計 ${FormatUtils.number(totalCount)} 張",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "共 $totalDays 天參戰 · $visibleMemberCount 位成員",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }

                    // Budget progress bar
                    if (monthBudget > 0 || monthCost > 0) {
                        val ratio = if (monthBudget > 0) (monthCost.toFloat() / monthBudget.toFloat()) else 0f
                        val barColor = when {
                            ratio >= 1f -> Color(0xFFFCA5A5)
                            ratio >= 0.85f -> Color(0xFFFDE047)
                            else -> Color.White
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = buildString {
                                        append("本月花費 ${FormatUtils.money(monthCost, state.settings.currencySymbol)}")
                                        if (monthTicketCost > 0) {
                                            append("（含門票/過數 ${FormatUtils.money(monthTicketCost, state.settings.currencySymbol)}）")
                                        }
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (monthBudget > 0) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "預算 ${FormatUtils.money(monthBudget, state.settings.currencySymbol)} (${(ratio * 100).toInt()}%)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White.copy(alpha = 0.9f)
                                    )
                                }
                            }
                            if (monthBudget > 0) {
                                LinearProgressIndicator(
                                    progress = { ratio.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = barColor,
                                    trackColor = Color.White.copy(alpha = 0.25f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick Ticket / Bank Transfer Receipt shortcut
        item {
            OutlinedButton(
                onClick = onAddExpense,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.ConfirmationNumber, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("預記門票價錢 / 上傳過數紀錄", fontWeight = FontWeight.SemiBold)
            }
        }

        // First-launch empty state: guide user to add first Cheki record OR import old backup
        if (state.records.isEmpty() && state.dailyExpenses.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.PhotoCamera,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            "歡迎使用 Chekmilog！",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "你可以立即新增第一筆 Cheki 拍立得紀錄，或選擇手機裡的舊紀錄備份檔一次匯入所有成員、頭像與拍立得紀錄！",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onAddRecord,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("新增第一筆 Cheki 紀錄", fontWeight = FontWeight.Bold)
                        }
                        FilledTonalButton(
                            onClick = onQuickImportClick,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.FileOpen, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("匯入舊紀錄備份檔", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Direct Member Filter Picker (Zero typing!) & Category filter
        if (state.records.isNotEmpty() || state.dailyExpenses.isNotEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { showMemberFilterDialog = true }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (selectedMember != null) {
                            MemberAvatar(member = selectedMember, size = 34.dp, borderWidth = 2.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = selectedMember.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val gName = selectedMember.groupId?.let { state.groupMap[it]?.name }.orEmpty()
                                val mCnt = filteredRecords.sumOf { it.count }
                                Text(
                                    text = buildString {
                                        if (gName.isNotBlank()) append("$gName · ")
                                        append("篩選結果 ${FormatUtils.number(mCnt)} 張")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = { selectedMemberId = null },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "清除成員篩選")
                            }
                        } else {
                            Icon(
                                Icons.Default.People,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "選擇成員篩選：全部成員",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                Icons.Default.ArrowDropDown,
                                contentDescription = "展開成員選單",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (state.categories.size > 1) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedCategoryId == null,
                                onClick = { selectedCategoryId = null },
                                label = { Text("全部分類") }
                            )
                        }
                        items(state.categories) { cat ->
                            FilterChip(
                                selected = selectedCategoryId == cat.id,
                                onClick = { selectedCategoryId = if (selectedCategoryId == cat.id) null else cat.id },
                                label = { Text(cat.name) }
                            )
                        }
                    }
                }
            }
        }

        // Date-grouped Timeline
        allDates.forEach { epochDay ->
            val dayRecords = recordsByDay[epochDay].orEmpty()
            val dayExpenses = expensesByDay[epochDay].orEmpty()
            val dayCount = dayRecords.sumOf { it.count }
            val dayCost = dayRecords.sumOf { state.effectiveTotalCost(it) } + dayExpenses.sumOf { it.amount }
            val isFutureDate = epochDay > todayEpochDay
            item(key = "header_$epochDay") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 2.dp, start = 4.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = FormatUtils.dateWithWeekday(epochDay),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        if (isFutureDate) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Text(
                                    text = "預定",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = buildString {
                            if (dayCount > 0) append("${FormatUtils.number(dayCount)} 張")
                            if (dayExpenses.isNotEmpty()) {
                                if (dayCount > 0) append(" · ")
                                append("${dayExpenses.size} 筆門票")
                            }
                            if (dayCost > 0) append(" · ${FormatUtils.money(dayCost, state.settings.currencySymbol)}")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            items(dayExpenses, key = { "exp_${it.id}" }) { exp ->
                DailyExpenseCard(
                    expense = exp,
                    currencySymbol = state.settings.currencySymbol,
                    onClick = { onEditExpense(exp) },
                    onPhotoClick = onPhotoClick
                )
            }

            items(dayRecords, key = { "rec_${it.id}" }) { rec ->
                val member = state.memberMap[rec.memberId]
                RecordCard(
                    record = rec,
                    member = member,
                    group = member?.groupId?.let { state.groupMap[it] },
                    category = rec.categoryId?.let { state.categoryMap[it] },
                    event = rec.eventId?.let { state.eventMap[it] },
                    hall = rec.hallId?.let { state.hallMap[it] },
                    photos = state.photosByRecord[rec.id].orEmpty(),
                    currencySymbol = state.settings.currencySymbol,
                    effectiveTotalCost = state.effectiveTotalCost(rec),
                    effectiveUnitPrice = state.effectiveUnitPrice(rec),
                    onClick = { onEditRecord(rec) },
                    onPhotoClick = onPhotoClick
                )
            }
        }

        if ((state.records.isNotEmpty() || state.dailyExpenses.isNotEmpty()) && filteredRecords.isEmpty() && filteredExpenses.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("找不到符合條件的紀錄", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (showMemberFilterDialog) {
        HomeMemberFilterDialog(
            members = sortedFilterMembers,
            groupMap = state.groupMap,
            countByMember = countByMember,
            selectedMemberId = selectedMemberId,
            onDismiss = { showMemberFilterDialog = false },
            onSelect = { id ->
                selectedMemberId = id
                showMemberFilterDialog = false
            }
        )
    }
}

@Composable
private fun HomeMemberFilterDialog(
    members: List<MemberEntity>,
    groupMap: Map<Long, GroupEntity>,
    countByMember: Map<Long, Int>,
    selectedMemberId: Long?,
    onDismiss: () -> Unit,
    onSelect: (Long?) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("選擇成員篩選") },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 440.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item(key = "all_members") {
                    val isAll = selectedMemberId == null
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isAll) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            )
                            .clickable { onSelect(null) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Groups,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "全部成員（顯示全部紀錄）",
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        if (isAll) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                items(members, key = { it.id }) { m ->
                    val isSelected = m.id == selectedMemberId
                    val gName = m.groupId?.let { groupMap[it]?.name }.orEmpty()
                    val cnt = countByMember[m.id] ?: 0
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                else Color.Transparent
                            )
                            .clickable { onSelect(m.id) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MemberAvatar(member = m, size = 38.dp, borderWidth = 2.dp, showFavoriteBadge = true)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                m.name,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (gName.isNotBlank()) {
                                Text(
                                    gName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            "${FormatUtils.number(cnt)} 張",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (isSelected) {
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Default.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("關閉") }
        }
    )
}
