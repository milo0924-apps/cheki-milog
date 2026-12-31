package com.chekilog.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chekilog.app.data.ChekiRecordEntity
import com.chekilog.app.data.MemberEntity
import com.chekilog.app.share.BarChartRaceRenderer
import com.chekilog.app.share.ShareCardConfig
import com.chekilog.app.share.ShareCardRenderer
import com.chekilog.app.share.ShareCardTemplate
import com.chekilog.app.share.ShareRankItem
import com.chekilog.app.ui.ChekiUiState
import com.chekilog.app.ui.ChekiViewModel
import com.chekilog.app.ui.components.FormatUtils
import com.chekilog.app.ui.components.MemberAvatar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

private enum class PeriodMode(val label: String) {
    MONTH("月份"),
    YEAR("年度"),
    ALL("全期間")
}

private enum class TallyMode(val label: String) {
    MEMBER("依成員"),
    GROUP("依團體"),
    CATEGORY("依分類")
}

private data class RankRowData(
    val key: String,
    val rank: Int,
    val title: String,
    val subtitle: String,
    val count: Int,
    val totalCost: Int,
    val percentage: Float,
    val color: Color,
    val colorInt: Int,
    val representativeMember: MemberEntity?
)

@Composable
fun StatsScreen(
    state: ChekiUiState,
    viewModel: ChekiViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var subTab by remember { mutableStateOf(0) } // 0=排行, 1=花費預算, 2=SNS分享卡
    var periodMode by remember { mutableStateOf(PeriodMode.MONTH) }
    var selectedYear by remember { mutableStateOf(LocalDate.now().year) }
    var selectedMonth by remember { mutableStateOf(YearMonth.now()) }
    var tallyMode by remember { mutableStateOf(TallyMode.MEMBER) }
    var mergeSamePerson by remember { mutableStateOf(state.settings.mergeSamePerson) }

    val filteredRecords = remember(state.records, periodMode, selectedYear, selectedMonth) {
        when (periodMode) {
            PeriodMode.ALL -> state.records
            PeriodMode.YEAR -> {
                val s = LocalDate.of(selectedYear, 1, 1).toEpochDay()
                val e = LocalDate.of(selectedYear, 12, 31).toEpochDay()
                state.records.filter { it.dateEpochDay in s..e }
            }
            PeriodMode.MONTH -> {
                val s = selectedMonth.atDay(1).toEpochDay()
                val e = selectedMonth.atEndOfMonth().toEpochDay()
                state.records.filter { it.dateEpochDay in s..e }
            }
        }
    }

    val filteredExpenses = remember(state.dailyExpenses, periodMode, selectedYear, selectedMonth) {
        when (periodMode) {
            PeriodMode.ALL -> state.dailyExpenses
            PeriodMode.YEAR -> {
                val s = LocalDate.of(selectedYear, 1, 1).toEpochDay()
                val e = LocalDate.of(selectedYear, 12, 31).toEpochDay()
                state.dailyExpenses.filter { it.dateEpochDay in s..e }
            }
            PeriodMode.MONTH -> {
                val s = selectedMonth.atDay(1).toEpochDay()
                val e = selectedMonth.atEndOfMonth().toEpochDay()
                state.dailyExpenses.filter { it.dateEpochDay in s..e }
            }
        }
    }

    val periodLabel = when (periodMode) {
        PeriodMode.ALL -> "全期間統計"
        PeriodMode.YEAR -> "${selectedYear}年 統計"
        PeriodMode.MONTH -> "${selectedMonth.year}年 ${selectedMonth.monthValue}月"
    }

    val totalCount = remember(filteredRecords) { filteredRecords.sumOf { it.count } }
    val totalTicketCost = remember(filteredExpenses) { filteredExpenses.sumOf { it.amount } }
    val totalCost = remember(filteredRecords, totalTicketCost, state.members, state.categories, state.settings.defaultChekiPrice) {
        filteredRecords.sumOf { state.effectiveTotalCost(it) } + totalTicketCost
    }
    val activeDays = remember(filteredRecords, state.memberMap) {
        filteredRecords
            .asSequence()
            .filter { rec ->
                rec.count > 0 && rec.dateEpochDay > 0L && state.memberMap[rec.memberId]?.isHidden == false
            }
            .map { it.dateEpochDay }
            .toSet()
            .size
    }

    // Build ranking rows
    val rankingRows = remember(filteredRecords, tallyMode, mergeSamePerson, state.members, state.groupMap, state.categoryMap, state.settings.defaultChekiPrice) {
        buildRankings(
            records = filteredRecords,
            tallyMode = tallyMode,
            mergeSamePerson = mergeSamePerson,
            state = state,
            totalCount = totalCount
        )
    }

    val memberRankingForShare = remember(filteredRecords, mergeSamePerson, state.members, state.groupMap, state.categoryMap, state.settings.defaultChekiPrice) {
        buildRankings(
            records = filteredRecords,
            tallyMode = TallyMode.MEMBER,
            mergeSamePerson = mergeSamePerson,
            state = state,
            totalCount = totalCount
        )
    }

    var showBudgetDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Sub-tab switcher
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            listOf("排行統計", "花費預算", "SNS 分享卡").forEachIndexed { idx, label ->
                SegmentedButton(
                    selected = subTab == idx,
                    onClick = { subTab = idx },
                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = 3),
                    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }

        // Shared Period Selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PeriodMode.entries.forEach { mode ->
                FilterChip(
                    selected = periodMode == mode,
                    onClick = { periodMode = mode },
                    label = { Text(mode.label) }
                )
            }
            Spacer(Modifier.weight(1f))
            if (periodMode == PeriodMode.YEAR) {
                IconButton(onClick = { selectedYear-- }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "前一年")
                }
                Text("$selectedYear", fontWeight = FontWeight.Bold)
                IconButton(onClick = { selectedYear++ }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "下一年")
                }
            } else if (periodMode == PeriodMode.MONTH) {
                IconButton(onClick = { selectedMonth = selectedMonth.minusMonths(1) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "前一個月")
                }
                Text("${selectedMonth.year}/${selectedMonth.monthValue}", fontWeight = FontWeight.Bold)
                IconButton(onClick = { selectedMonth = selectedMonth.plusMonths(1) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "下一個月")
                }
            }
        }

        when (subTab) {
            0 -> {
                // Ranking Tab
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Summary KPI 2x2 grid (總張數 / 參戰天數 / 總人數 / 總花費)
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                KpiCard("總張數", "${FormatUtils.number(totalCount)} 張", Modifier.weight(1f))
                                KpiCard("參戰天數", "$activeDays 天", Modifier.weight(1f))
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                KpiCard("總人數", "${FormatUtils.number(memberRankingForShare.size)} 人", Modifier.weight(1f))
                                KpiCard(
                                    "總花費",
                                    if (totalCost > 0) FormatUtils.money(totalCost, state.settings.currencySymbol) else "—",
                                    Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // Tally mode & Merge same person controls
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TallyMode.entries.forEach { m ->
                                    FilterChip(
                                        selected = tallyMode == m,
                                        onClick = { tallyMode = m },
                                        label = { Text(m.label) }
                                    )
                                }
                            }
                            if (tallyMode == TallyMode.MEMBER) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("合併同一人", style = MaterialTheme.typography.labelMedium)
                                    Spacer(Modifier.width(4.dp))
                                    Switch(checked = mergeSamePerson, onCheckedChange = {
                                        mergeSamePerson = it
                                        viewModel.prefs.setMergeSamePerson(it)
                                    })
                                }
                            }
                        }
                    }

                    if (rankingRows.isEmpty()) {
                        item {
                            Text(
                                "此期間尚無紀錄",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(32.dp)
                            )
                        }
                    } else {
                        val maxCount = rankingRows.maxOf { it.count }.coerceAtLeast(1)
                        items(rankingRows, key = { it.key }) { row ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                tonalElevation = 1.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Rank Medal
                                    Text(
                                        text = "${row.rank}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = when (row.rank) {
                                            1 -> Color(0xFFEAB308)
                                            2 -> Color(0xFF94A3B8)
                                            3 -> Color(0xFFD97706)
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.width(28.dp)
                                    )

                                    if (row.representativeMember != null) {
                                        MemberAvatar(member = row.representativeMember, size = 44.dp, borderWidth = 2.5.dp)
                                        Spacer(Modifier.width(10.dp))
                                    }

                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.Bottom
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = row.title,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (row.subtitle.isNotBlank()) {
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(
                                                        text = row.subtitle,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            Text(
                                                text = "${FormatUtils.number(row.count)} 張",
                                                fontWeight = FontWeight.ExtraBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }

                                        // Proportion bar
                                        LinearProgressIndicator(
                                            progress = { (row.count.toFloat() / maxCount.toFloat()).coerceIn(0.04f, 1f) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(7.dp)
                                                .clip(RoundedCornerShape(4.dp)),
                                            color = row.color,
                                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = String.format(Locale.US, "%.1f%%", row.percentage),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (row.totalCost > 0) {
                                                Text(
                                                    text = FormatUtils.money(row.totalCost, state.settings.currencySymbol),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                // Cost & Budget Analytics Tab
                val targetMonth = if (periodMode == PeriodMode.MONTH) selectedMonth else YearMonth.now()
                val mStart = targetMonth.atDay(1).toEpochDay()
                val mEnd = targetMonth.atEndOfMonth().toEpochDay()
                val targetMonthRecs = state.records.filter { it.dateEpochDay in mStart..mEnd }
                val targetMonthExpenses = state.dailyExpenses.filter { it.dateEpochDay in mStart..mEnd }
                val targetMonthChekiCost = targetMonthRecs.sumOf { state.effectiveTotalCost(it) }
                val targetMonthTicketCost = targetMonthExpenses.sumOf { it.amount }
                val targetMonthCost = targetMonthChekiCost + targetMonthTicketCost
                val targetMonthBudget = state.budgetForMonth(targetMonth)
                val budgetRatio = if (targetMonthBudget > 0) targetMonthCost.toFloat() / targetMonthBudget.toFloat() else 0f

                // Last 6 months spend trend
                val last6Months = remember(targetMonth, state.records, state.dailyExpenses, state.members, state.categories, state.settings.defaultChekiPrice) {
                    (5 downTo 0).map { offset ->
                        val ym = targetMonth.minusMonths(offset.toLong())
                        val s = ym.atDay(1).toEpochDay()
                        val e = ym.atEndOfMonth().toEpochDay()
                        val recs = state.records.filter { it.dateEpochDay in s..e }
                        val exps = state.dailyExpenses.filter { it.dateEpochDay in s..e }
                        Triple(ym, recs.sumOf { state.effectiveTotalCost(it) } + exps.sumOf { it.amount }, recs.sumOf { it.count })
                    }
                }

                val costByMember = remember(filteredRecords, mergeSamePerson, state.members, state.groupMap, state.categoryMap, state.settings.defaultChekiPrice) {
                    buildRankings(filteredRecords, TallyMode.MEMBER, mergeSamePerson, state, totalCount)
                        .filter { it.totalCost > 0 }
                        .sortedByDescending { it.totalCost }
                }

                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Monthly Budget Card
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "${targetMonth.year}年${targetMonth.monthValue}月 預算進度",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    TextButton(onClick = { showBudgetDialog = true }) {
                                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("調整預算")
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    Text(
                                        text = FormatUtils.money(targetMonthCost, state.settings.currencySymbol),
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (budgetRatio >= 1f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "/ ${FormatUtils.money(targetMonthBudget, state.settings.currencySymbol)}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (targetMonthTicketCost > 0) {
                                    Text(
                                        text = "拍立得 ${FormatUtils.money(targetMonthChekiCost, state.settings.currencySymbol)} · 門票/過數 ${FormatUtils.money(targetMonthTicketCost, state.settings.currencySymbol)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { budgetRatio.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(10.dp)
                                        .clip(RoundedCornerShape(5.dp)),
                                    color = when {
                                        budgetRatio >= 1f -> MaterialTheme.colorScheme.error
                                        budgetRatio >= 0.85f -> Color(0xFFF59E0B)
                                        else -> MaterialTheme.colorScheme.primary
                                    },
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                                val diff = targetMonthBudget - targetMonthCost
                                Text(
                                    text = if (diff >= 0) {
                                        "剩餘額度 ${FormatUtils.money(diff, state.settings.currencySymbol)}（已使用 ${(budgetRatio * 100).toInt()}%）"
                                    } else {
                                        "已超出預算 ${FormatUtils.money(-diff, state.settings.currencySymbol)}！"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (diff < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Average cost KPIs
                    item {
                        val avgPerCheki = if (totalCount > 0) totalCost / totalCount else 0
                        val avgPerDay = if (activeDays > 0) totalCost / activeDays else 0
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KpiCard("$periodLabel 總花費", FormatUtils.money(totalCost, state.settings.currencySymbol), Modifier.weight(1f))
                            KpiCard("平均單張", FormatUtils.money(avgPerCheki, state.settings.currencySymbol), Modifier.weight(1f))
                            KpiCard("場均花費", FormatUtils.money(avgPerDay, state.settings.currencySymbol), Modifier.weight(1f))
                        }
                    }

                    // 6-Month Bar Chart
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("近 6 個月花費趨勢", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                val maxVal = maxOf(last6Months.maxOf { it.second }, targetMonthBudget, 1)
                                val primaryColor = MaterialTheme.colorScheme.primary
                                val barTrack = MaterialTheme.colorScheme.surfaceVariant
                                val budgetLineColor = Color(0xFFEF4444)

                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(150.dp)
                                ) {
                                    val barSlotW = size.width / 6f
                                    val barW = barSlotW * 0.48f
                                    last6Months.forEachIndexed { idx, (_, cost, _) ->
                                        val left = idx * barSlotW + (barSlotW - barW) / 2f
                                        drawRoundRect(
                                            color = barTrack,
                                            topLeft = Offset(left, 0f),
                                            size = Size(barW, size.height),
                                            cornerRadius = CornerRadius(10f, 10f)
                                        )
                                        val h = (cost.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f) * size.height
                                        if (h > 2f) {
                                            drawRoundRect(
                                                color = if (cost > targetMonthBudget && targetMonthBudget > 0) budgetLineColor else primaryColor,
                                                topLeft = Offset(left, size.height - h),
                                                size = Size(barW, h),
                                                cornerRadius = CornerRadius(10f, 10f)
                                            )
                                        }
                                    }
                                    if (targetMonthBudget > 0) {
                                        val y = size.height * (1f - (targetMonthBudget.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f))
                                        drawLine(
                                            color = budgetLineColor.copy(alpha = 0.65f),
                                            start = Offset(0f, y),
                                            end = Offset(size.width, y),
                                            strokeWidth = 3f
                                        )
                                    }
                                }
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    last6Months.forEach { (ym, cost, cnt) ->
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text("${ym.monthValue}月", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                            Text(
                                                if (cost >= 1000) "${cost / 1000}k" else "$cost",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text("${cnt}張", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Hint if no cost recorded yet
                    if (totalCost == 0 && totalCount > 0) {
                        item {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Default.TipsAndUpdates, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text(
                                        "剛匯入舊紀錄嗎？可至「設定 → 花費幣別、預設單價與月預算」調整預設單張價錢，立即自動計算完整花費報表！",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }

                    if (costByMember.isNotEmpty()) {
                        item {
                            Text("成員花費排行", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        val maxCost = costByMember.maxOf { it.totalCost }.coerceAtLeast(1)
                        items(costByMember.take(10), key = { "cost_${it.key}" }) { row ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                tonalElevation = 1.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    MemberAvatar(member = row.representativeMember, size = 40.dp, borderWidth = 2.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(row.title, fontWeight = FontWeight.Bold)
                                            Text(
                                                FormatUtils.money(row.totalCost, state.settings.currencySymbol),
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        LinearProgressIndicator(
                                            progress = { (row.totalCost.toFloat() / maxCost.toFloat()).coerceIn(0.04f, 1f) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(3.dp)),
                                            color = row.color,
                                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                // SNS Share Card Studio Tab
                var template by remember { mutableStateOf(ShareCardTemplate.RANKING) }
                var showGroupName by remember { mutableStateOf(true) }
                var showCount by remember { mutableStateOf(true) }
                var showPercentage by remember { mutableStateOf(true) }
                var showCost by remember { mutableStateOf(false) }
                var darkCard by remember { mutableStateOf(false) }
                var showAllInOneCard by remember { mutableStateOf(true) }
                var maxLongCardItems by remember { mutableIntStateOf(0) } // 0 = 全部
                var pageIndex by remember { mutableIntStateOf(0) }
                var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
                var isRendering by remember { mutableStateOf(false) }

                val totalMemberCount = memberRankingForShare.size
                val effectiveMaxItems = if (maxLongCardItems <= 0 || maxLongCardItems >= totalMemberCount) {
                    0
                } else {
                    maxLongCardItems
                }
                val displayedCount = if (effectiveMaxItems == 0) totalMemberCount else effectiveMaxItems

                val totalPages = remember(template, showAllInOneCard, memberRankingForShare) {
                    if (showAllInOneCard && template == ShareCardTemplate.RANKING) 1
                    else if (template == ShareCardTemplate.REPORT) 1
                    else {
                        val size = if (template == ShareCardTemplate.PHOTO_GRID) 9 else 8
                        ((memberRankingForShare.size + size - 1) / size).coerceAtLeast(1)
                    }
                }
                LaunchedEffect(totalPages, template) {
                    if (pageIndex >= totalPages) pageIndex = 0
                }

                val shareConfig = remember(
                    template, periodLabel, totalCount, totalCost, activeDays,
                    showGroupName, showCount, showPercentage, showCost, darkCard,
                    showAllInOneCard, effectiveMaxItems, pageIndex,
                    state.settings.themeColor, state.settings.currencySymbol, memberRankingForShare
                ) {
                    ShareCardConfig(
                        template = template,
                        title = "推し活 Cheki 排行",
                        periodLabel = periodLabel,
                        totalCount = totalCount,
                        totalCost = totalCost,
                        activeDays = activeDays,
                        currencySymbol = state.settings.currencySymbol,
                        showGroupName = showGroupName,
                        showCount = showCount,
                        showPercentage = showPercentage,
                        showCost = showCost,
                        darkBackground = darkCard,
                        accentTheme = state.settings.themeColor,
                        items = memberRankingForShare.map { r ->
                            ShareRankItem(
                                rank = r.rank,
                                name = r.title,
                                groupName = r.subtitle,
                                count = r.count,
                                totalCost = r.totalCost,
                                percentage = r.percentage,
                                colorInt = r.colorInt,
                                imagePath = r.representativeMember?.imagePath
                            )
                        },
                        pageIndex = pageIndex.coerceIn(0, (totalPages - 1).coerceAtLeast(0)),
                        showAllInOneCard = showAllInOneCard,
                        maxLongCardItems = effectiveMaxItems
                    )
                }

                // Bar Chart Race state
                var raceTopN by remember { mutableIntStateOf(12) }
                var raceDurationSec by remember { mutableFloatStateOf(10f) } // 14=慢, 10=標準, 6=快
                var raceProgress by remember { mutableFloatStateOf(1f) }
                var racePlaying by remember { mutableStateOf(false) }
                var isExportingVideo by remember { mutableStateOf(false) }
                var videoExportProgress by remember { mutableFloatStateOf(0f) }
                var racePreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }

                val raceData = remember(
                    template, filteredRecords, state.members, mergeSamePerson, periodMode
                ) {
                    if (template == ShareCardTemplate.BAR_RACE) {
                        BarChartRaceRenderer.buildRaceData(
                            records = filteredRecords,
                            state = state,
                            mergeSamePerson = mergeSamePerson,
                            isMonthMode = periodMode == PeriodMode.MONTH
                        )
                    } else null
                }

                // Cache avatars when in BAR_RACE mode
                var raceAvatars by remember { mutableStateOf<Map<String, Bitmap>>(emptyMap()) }
                DisposableEffect(raceData) {
                    val loaded = if (raceData != null && raceData.members.isNotEmpty()) {
                        BarChartRaceRenderer.loadAvatarCache(raceData.members, sizePx = 72)
                    } else emptyMap()
                    raceAvatars = loaded
                    onDispose {
                        BarChartRaceRenderer.recycleAvatarCache(loaded)
                    }
                }

                // Auto-play once when entering BAR_RACE or changing period
                LaunchedEffect(template, raceData) {
                    if (template == ShareCardTemplate.BAR_RACE && raceData != null && raceData.keyframes.isNotEmpty()) {
                        raceProgress = 0f
                        racePlaying = true
                    } else {
                        racePlaying = false
                    }
                }

                // Playback animation loop (~30fps)
                LaunchedEffect(racePlaying, raceDurationSec, template, raceData) {
                    if (template != ShareCardTemplate.BAR_RACE || !racePlaying || raceData == null || raceData.keyframes.isEmpty()) return@LaunchedEffect
                    if (raceProgress >= 0.999f) raceProgress = 0f
                    val stepMs = 33L
                    val stepProgress = stepMs / (raceDurationSec * 1000f)
                    while (racePlaying && raceProgress < 1f) {
                        raceProgress = (raceProgress + stepProgress).coerceAtMost(1f)
                        delay(stepMs)
                    }
                    if (raceProgress >= 1f) racePlaying = false
                }

                // Render current race frame for live preview
                LaunchedEffect(template, raceData, raceAvatars, raceProgress, raceTopN, darkCard, state.settings.themeColor) {
                    if (template == ShareCardTemplate.BAR_RACE && raceData != null) {
                        racePreviewBitmap = BarChartRaceRenderer.renderPreviewBitmap(
                            data = raceData,
                            avatars = raceAvatars,
                            progress = raceProgress,
                            topN = raceTopN,
                            darkBackground = darkCard,
                            accentTheme = state.settings.themeColor
                        )
                    }
                }

                LaunchedEffect(shareConfig, template) {
                    if (template == ShareCardTemplate.BAR_RACE) return@LaunchedEffect
                    isRendering = true
                    previewBitmap = ShareCardRenderer.renderBitmap(shareConfig)
                    isRendering = false
                }

                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Template chips (horizontally scrollable for 4 templates)
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(ShareCardTemplate.entries) { t ->
                                FilterChip(
                                    selected = template == t,
                                    onClick = { template = t },
                                    label = { Text(t.label) }
                                )
                            }
                        }
                    }

                    if (template == ShareCardTemplate.BAR_RACE) {
                        // Animated Bar Chart Race Preview Card
                        item {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                tonalElevation = 2.dp,
                                shadowElevation = 3.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(BarChartRaceRenderer.VIDEO_WIDTH.toFloat() / BarChartRaceRenderer.VIDEO_HEIGHT.toFloat()),
                                    contentAlignment = Alignment.Center
                                ) {
                                    racePreviewBitmap?.let { bmp ->
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "動態跑分表預覽",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    // Subtle center play/replay overlay when paused
                                    if (!racePlaying && !isExportingVideo && (raceData?.keyframes?.isNotEmpty() == true)) {
                                        FilledIconButton(
                                            onClick = {
                                                if (raceProgress >= 0.99f) raceProgress = 0f
                                                racePlaying = true
                                            },
                                            modifier = Modifier.size(58.dp),
                                            colors = IconButtonDefaults.filledIconButtonColors(
                                                containerColor = Color.Black.copy(alpha = 0.55f),
                                                contentColor = Color.White
                                            )
                                        ) {
                                            Icon(
                                                imageVector = if (raceProgress >= 0.99f) Icons.Default.Replay else Icons.Default.PlayArrow,
                                                contentDescription = "播放",
                                                modifier = Modifier.size(32.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Playback Controls + Scrubber
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                tonalElevation = 1.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    IconButton(
                                        onClick = {
                                            if (racePlaying) {
                                                racePlaying = false
                                            } else {
                                                if (raceProgress >= 0.99f) raceProgress = 0f
                                                racePlaying = true
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (racePlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = if (racePlaying) "暫停" else "播放"
                                        )
                                    }
                                    Slider(
                                        value = raceProgress,
                                        onValueChange = {
                                            racePlaying = false
                                            raceProgress = it
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            raceProgress = 0f
                                            racePlaying = true
                                        }
                                    ) {
                                        Icon(Icons.Default.Replay, contentDescription = "重播")
                                    }
                                }
                            }
                        }

                        // Export MP4 Video Buttons
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (isExportingVideo) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        LinearProgressIndicator(
                                            progress = { videoExportProgress.coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                                        )
                                        Text(
                                            "正在產生高畫質 MP4 影片... ${(videoExportProgress * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(
                                        enabled = !isExportingVideo && (raceData?.keyframes?.isNotEmpty() == true),
                                        onClick = {
                                            val rd = raceData ?: return@OutlinedButton
                                            racePlaying = false
                                            scope.launch {
                                                isExportingVideo = true
                                                videoExportProgress = 0f
                                                runCatching {
                                                    val mp4 = BarChartRaceRenderer.exportMp4(
                                                        context = context,
                                                        data = rd,
                                                        topN = raceTopN,
                                                        darkBackground = darkCard,
                                                        accentTheme = state.settings.themeColor,
                                                        durationSeconds = raceDurationSec,
                                                        onProgress = { videoExportProgress = it }
                                                    )
                                                    val ok = BarChartRaceRenderer.saveVideoToGallery(context, mp4)
                                                    viewModel.showMessage(if (ok) "已儲存動態跑分表 MP4 至相簿 (Movies/Chekmilog)" else "影片儲存失敗")
                                                }.onFailure { err ->
                                                    viewModel.showMessage("影片匯出失敗：${err.message}")
                                                }
                                                isExportingVideo = false
                                            }
                                        },
                                        modifier = Modifier.weight(1f).height(48.dp),
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Icon(Icons.Default.VideoLibrary, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("儲存 MP4", fontWeight = FontWeight.Bold)
                                    }
                                    Button(
                                        enabled = !isExportingVideo && (raceData?.keyframes?.isNotEmpty() == true),
                                        onClick = {
                                            val rd = raceData ?: return@Button
                                            racePlaying = false
                                            scope.launch {
                                                isExportingVideo = true
                                                videoExportProgress = 0f
                                                runCatching {
                                                    val mp4 = BarChartRaceRenderer.exportMp4(
                                                        context = context,
                                                        data = rd,
                                                        topN = raceTopN,
                                                        darkBackground = darkCard,
                                                        accentTheme = state.settings.themeColor,
                                                        durationSeconds = raceDurationSec,
                                                        onProgress = { videoExportProgress = it }
                                                    )
                                                    ShareCardRenderer.shareFile(context, mp4, "video/mp4", "分享 Chekmilog 動態跑分表影片")
                                                }.onFailure { err ->
                                                    viewModel.showMessage("影片分享失敗：${err.message}")
                                                }
                                                isExportingVideo = false
                                            }
                                        },
                                        modifier = Modifier.weight(1f).height(48.dp),
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Icon(Icons.Default.Share, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("分享影片", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        // Race Customization Options
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                tonalElevation = 1.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("動態跑分表設定", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("顯示名次數量", style = MaterialTheme.typography.labelLarge)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf(8, 10, 12, 15).forEach { n ->
                                            FilterChip(
                                                selected = raceTopN == n,
                                                onClick = { raceTopN = n },
                                                label = { Text("前 $n 名") }
                                            )
                                        }
                                    }
                                    Text("動畫播放速度", style = MaterialTheme.typography.labelLarge)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf(14f to "慢 (14秒)", 10f to "標準 (10秒)", 6f to "快 (6秒)").forEach { (sec, lbl) ->
                                            FilterChip(
                                                selected = raceDurationSec == sec,
                                                onClick = { raceDurationSec = sec },
                                                label = { Text(lbl) }
                                            )
                                        }
                                    }
                                    ToggleRow("深色背景風格", darkCard) { darkCard = it }
                                }
                            }
                        }
                    } else {
                    // Page navigation when multi-page
                    if (totalPages > 1) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                tonalElevation = 1.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    TextButton(
                                        onClick = { if (pageIndex > 0) pageIndex-- },
                                        enabled = pageIndex > 0
                                    ) { Text("◀ 上一頁") }
                                    Text(
                                        "第 ${pageIndex + 1} / $totalPages 頁（共 ${memberRankingForShare.size} 位成員）",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    TextButton(
                                        onClick = { if (pageIndex < totalPages - 1) pageIndex++ },
                                        enabled = pageIndex < totalPages - 1
                                    ) { Text("下一頁 ▶") }
                                }
                            }
                        }
                    }

                    // Live Card Preview
                    item {
                        val previewRatio = 1080f / ShareCardRenderer.getCardHeight(shareConfig).toFloat()
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            tonalElevation = 2.dp,
                            shadowElevation = 3.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(previewRatio),
                                contentAlignment = Alignment.Center
                            ) {
                                previewBitmap?.let { bmp ->
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "分享圖卡預覽",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                if (isRendering) {
                                    CircularProgressIndicator()
                                }
                            }
                        }
                    }

                    // Save & Share Action Buttons
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        val bmp = previewBitmap ?: return@OutlinedButton
                                        scope.launch {
                                            val ok = ShareCardRenderer.saveBitmapToGallery(context, bmp)
                                            viewModel.showMessage(if (ok) "已儲存圖卡至相簿 (Pictures/ChekiLog)" else "儲存失敗")
                                        }
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (totalPages > 1) "儲存此頁" else "儲存相簿", fontWeight = FontWeight.Bold)
                                }
                                Button(
                                    onClick = {
                                        val bmp = previewBitmap ?: return@Button
                                        scope.launch {
                                            ShareCardRenderer.shareBitmap(context, bmp)
                                        }
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (totalPages > 1) "分享此頁" else "分享到 SNS", fontWeight = FontWeight.Bold)
                                }
                            }
                            if (totalPages > 1) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                var okCount = 0
                                                for (p in 0 until totalPages) {
                                                    val bmp = ShareCardRenderer.renderBitmap(shareConfig.copy(pageIndex = p))
                                                    if (ShareCardRenderer.saveBitmapToGallery(context, bmp)) okCount++
                                                    bmp.recycle()
                                                }
                                                viewModel.showMessage("已儲存全部 $okCount / $totalPages 頁至相簿")
                                            }
                                        },
                                        modifier = Modifier.weight(1f).height(44.dp),
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Text("儲存全部 $totalPages 頁", fontWeight = FontWeight.Bold)
                                    }
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                val list = (0 until totalPages).map { p ->
                                                    ShareCardRenderer.renderBitmap(shareConfig.copy(pageIndex = p))
                                                }
                                                ShareCardRenderer.shareBitmaps(context, list)
                                                list.forEach { it.recycle() }
                                            }
                                        },
                                        modifier = Modifier.weight(1f).height(44.dp),
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Text("一次分享全部 $totalPages 頁", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    // Customization Toggles
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text("圖卡顯示項目", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                if (template == ShareCardTemplate.RANKING && totalMemberCount > 0) {
                                    ToggleRow("單張長圖模式（關閉則每 8 位自動分頁）", showAllInOneCard) { showAllInOneCard = it }
                                    if (showAllInOneCard) {
                                        Spacer(Modifier.height(6.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "顯示成員數量",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                IconButton(
                                                    onClick = {
                                                        val cur = if (effectiveMaxItems == 0) totalMemberCount else effectiveMaxItems
                                                        if (cur > 1) maxLongCardItems = cur - 1
                                                    },
                                                    enabled = displayedCount > 1,
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(Icons.Default.Remove, contentDescription = "減少", modifier = Modifier.size(18.dp))
                                                }
                                                Text(
                                                    text = if (effectiveMaxItems == 0) "全部 ($totalMemberCount)" else "$displayedCount 位",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                IconButton(
                                                    onClick = {
                                                        val cur = if (effectiveMaxItems == 0) totalMemberCount else effectiveMaxItems
                                                        if (cur < totalMemberCount) {
                                                            maxLongCardItems = if (cur + 1 >= totalMemberCount) 0 else cur + 1
                                                        }
                                                    },
                                                    enabled = effectiveMaxItems != 0 && displayedCount < totalMemberCount,
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(Icons.Default.Add, contentDescription = "增加", modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
                                        ) {
                                            val presets = listOf(5, 10, 15, 20).filter { it < totalMemberCount }
                                            items(presets) { n ->
                                                FilterChip(
                                                    selected = effectiveMaxItems == n,
                                                    onClick = { maxLongCardItems = n },
                                                    label = { Text("Top $n") }
                                                )
                                            }
                                            item {
                                                FilterChip(
                                                    selected = effectiveMaxItems == 0,
                                                    onClick = { maxLongCardItems = 0 },
                                                    label = { Text("全部 ($totalMemberCount)") }
                                                )
                                            }
                                        }
                                    }
                                }
                                ToggleRow("顯示團體名稱", showGroupName) { showGroupName = it }
                                ToggleRow("顯示拍攝張數", showCount) { showCount = it }
                                ToggleRow("顯示百分比", showPercentage) { showPercentage = it }
                                ToggleRow("顯示花費金額（公開分享可隱藏）", showCost) { showCost = it }
                                ToggleRow("深色背景風格", darkCard) { darkCard = it }
                            }
                        }
                    }
                    }
                }
            }
        }
    }

    if (showBudgetDialog) {
        val targetMonth = if (periodMode == PeriodMode.MONTH) selectedMonth else YearMonth.now()
        var text by remember { mutableStateOf(state.budgetForMonth(targetMonth).toString()) }
        AlertDialog(
            onDismissRequest = { showBudgetDialog = false },
            title = { Text("設定 ${targetMonth.year}年${targetMonth.monthValue}月 預算") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { c -> c.isDigit() } },
                    label = { Text("預算金額 (${state.settings.currencySymbol})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.setMonthBudget(targetMonth, text.toIntOrNull() ?: 0)
                    showBudgetDialog = false
                }) { Text("儲存") }
            },
            dismissButton = {
                TextButton(onClick = { showBudgetDialog = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun KpiCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun buildRankings(
    records: List<ChekiRecordEntity>,
    tallyMode: TallyMode,
    mergeSamePerson: Boolean,
    state: ChekiUiState,
    totalCount: Int
): List<RankRowData> {
    if (records.isEmpty()) return emptyList()
    val denom = totalCount.coerceAtLeast(1).toFloat()

    return when (tallyMode) {
        TallyMode.MEMBER -> {
            val visibleRecords = records.filter { state.memberMap[it.memberId]?.isHidden != true }
            val grouped = visibleRecords.groupBy { rec ->
                val m = state.memberMap[rec.memberId]
                if (mergeSamePerson && m?.samePersonId != null) {
                    "sp_${m.samePersonId}"
                } else {
                    "m_${rec.memberId}"
                }
            }
            val raw = grouped.map { (key, list) ->
                val cnt = list.sumOf { it.count }
                val cost = list.sumOf { state.effectiveTotalCost(it) }
                val repMember = if (key.startsWith("sp_")) {
                    val sid = key.removePrefix("sp_").toInt()
                    val membersInGroup = state.members.filter { it.samePersonId == sid && !it.isHidden }.sortedBy { it.samePersonOrder }
                    // Pick primary by samePersonOrder or most frequent in this period
                    membersInGroup.firstOrNull() ?: state.memberMap[list.first().memberId]
                } else {
                    state.memberMap[list.first().memberId]
                }
                val gName = repMember?.groupId?.let { state.groupMap[it]?.name }.orEmpty()
                RankRowData(
                    key = key,
                    rank = 0,
                    title = repMember?.name ?: "未知成員",
                    subtitle = gName,
                    count = cnt,
                    totalCost = cost,
                    percentage = cnt * 100f / denom,
                    color = FormatUtils.memberColor(repMember),
                    colorInt = FormatUtils.memberColorInt(repMember),
                    representativeMember = repMember
                )
            }.sortedByDescending { it.count }
            raw.mapIndexed { idx, item -> item.copy(rank = idx + 1) }
        }

        TallyMode.GROUP -> {
            val visibleRecords = records.filter { state.memberMap[it.memberId]?.isHidden != true }
            val grouped = visibleRecords.groupBy { rec ->
                state.memberMap[rec.memberId]?.groupId ?: -1L
            }
            val raw = grouped.map { (gid, list) ->
                val cnt = list.sumOf { it.count }
                val cost = list.sumOf { state.effectiveTotalCost(it) }
                val gName = if (gid > 0) state.groupMap[gid]?.name ?: "未知團體" else "未分組"
                val topMember = list.groupBy { it.memberId }.maxByOrNull { (_, l) -> l.sumOf { it.count } }?.key?.let { state.memberMap[it] }
                RankRowData(
                    key = "g_$gid",
                    rank = 0,
                    title = gName,
                    subtitle = "${list.map { it.memberId }.toSet().size} 位成員",
                    count = cnt,
                    totalCost = cost,
                    percentage = cnt * 100f / denom,
                    color = FormatUtils.memberColor(topMember),
                    colorInt = FormatUtils.memberColorInt(topMember),
                    representativeMember = topMember
                )
            }.sortedByDescending { it.count }
            raw.mapIndexed { idx, item -> item.copy(rank = idx + 1) }
        }

        TallyMode.CATEGORY -> {
            val grouped = records.groupBy { it.categoryId ?: -1L }
            val palette = listOf(Color(0xFFEC4899), Color(0xFF0EA5E9), Color(0xFF8B5CF6), Color(0xFF10B981), Color(0xFFF59E0B))
            val raw = grouped.entries.mapIndexed { i, (cid, list) ->
                val cnt = list.sumOf { it.count }
                val cost = list.sumOf { state.effectiveTotalCost(it) }
                val cName = if (cid > 0) state.categoryMap[cid]?.name ?: "未分類" else "未分類"
                val col = palette[i % palette.size]
                RankRowData(
                    key = "c_$cid",
                    rank = 0,
                    title = cName,
                    subtitle = "${list.size} 筆紀錄",
                    count = cnt,
                    totalCost = cost,
                    percentage = cnt * 100f / denom,
                    color = col,
                    colorInt = android.graphics.Color.rgb((col.red * 255).toInt(), (col.green * 255).toInt(), (col.blue * 255).toInt()),
                    representativeMember = null
                )
            }.sortedByDescending { it.count }
            raw.mapIndexed { idx, item -> item.copy(rank = idx + 1) }
        }
    }
}
