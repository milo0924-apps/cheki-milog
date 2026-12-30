package com.chekilog.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chekilog.app.data.ChekiRecordEntity
import com.chekilog.app.data.DailyExpenseEntity
import com.chekilog.app.ui.ChekiUiState
import com.chekilog.app.ui.components.DailyExpenseCard
import com.chekilog.app.ui.components.FormatUtils
import com.chekilog.app.ui.components.MemberAvatar
import com.chekilog.app.ui.components.RecordCard
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun CalendarScreen(
    state: ChekiUiState,
    onEditRecord: (ChekiRecordEntity) -> Unit,
    onAddExpenseForDate: (LocalDate) -> Unit,
    onAddDrinkForDate: (LocalDate) -> Unit,
    onEditExpense: (DailyExpenseEntity) -> Unit,
    onPhotoClick: (String) -> Unit
) {
    val context = LocalContext.current
    var currentMonth by remember { mutableStateOf(YearMonth.now()) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }

    val recordsByDay = remember(state.records, state.memberMap) {
        state.records
            .filter { it.count > 0 && it.dateEpochDay > 0L && state.memberMap[it.memberId]?.isHidden == false }
            .groupBy { it.dateEpochDay }
    }
    val expensesByDay = state.dailyExpensesByDay

    val monthStart = currentMonth.atDay(1).toEpochDay()
    val monthEnd = currentMonth.atEndOfMonth().toEpochDay()
    val monthRecords = remember(state.records, monthStart, monthEnd) {
        state.records.filter { it.dateEpochDay in monthStart..monthEnd }
    }
    val monthExpenses = remember(state.dailyExpenses, monthStart, monthEnd) {
        state.dailyExpenses.filter { it.dateEpochDay in monthStart..monthEnd }
    }
    val monthCount = monthRecords.sumOf { it.count }
    val monthCost = monthRecords.sumOf { state.effectiveTotalCost(it) } + monthExpenses.sumOf { it.amount }
    val monthActiveDays = remember(recordsByDay, monthStart, monthEnd) {
        recordsByDay.keys.count { it in monthStart..monthEnd }
    }

    val selectedDayRecords = remember(recordsByDay, selectedDate) {
        recordsByDay[selectedDate.toEpochDay()]
            .orEmpty()
            .sortedWith(compareByDescending<ChekiRecordEntity> { it.count }.thenByDescending { it.id })
    }
    val selectedDayExpenses = remember(expensesByDay, selectedDate) {
        expensesByDay[selectedDate.toEpochDay()]
            .orEmpty()
            .sortedByDescending { it.id }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Month header & navigator (supports horizontal swipe left/right to change month!)
        item {
            var dragAccumulatedX by remember { mutableFloatStateOf(0f) }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { dragAccumulatedX = 0f },
                            onDragEnd = {
                                if (dragAccumulatedX < -90f) {
                                    currentMonth = currentMonth.plusMonths(1)
                                } else if (dragAccumulatedX > 90f) {
                                    currentMonth = currentMonth.minusMonths(1)
                                }
                                dragAccumulatedX = 0f
                            },
                            onDragCancel = { dragAccumulatedX = 0f },
                            onHorizontalDrag = { _, dragAmount ->
                                dragAccumulatedX += dragAmount
                            }
                        )
                    }
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { currentMonth = currentMonth.minusMonths(1) }) {
                            Icon(Icons.Default.ChevronLeft, contentDescription = "上個月")
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "${currentMonth.year}年 ${currentMonth.monthValue}月",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = buildString {
                                    append("${FormatUtils.number(monthCount)} 張 · $monthActiveDays 天")
                                    if (monthCost > 0) append(" · ${FormatUtils.money(monthCost, state.settings.currencySymbol)}")
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Row {
                            TextButton(onClick = {
                                currentMonth = YearMonth.now()
                                selectedDate = LocalDate.now()
                            }) { Text("今天") }
                            IconButton(onClick = { currentMonth = currentMonth.plusMonths(1) }) {
                                Icon(Icons.Default.ChevronRight, contentDescription = "下個月")
                            }
                        }
                    }

                    // Weekday header (Sun..Sat)
                    Row(modifier = Modifier.fillMaxWidth()) {
                        listOf("日", "一", "二", "三", "四", "五", "六").forEachIndexed { idx, label ->
                            Text(
                                text = label,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = when (idx) {
                                    0 -> Color(0xFFEF4444)
                                    6 -> Color(0xFF3B82F6)
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }

                    // Calendar grid cells with smooth horizontal slide animation on month change
                    val today = LocalDate.now()
                    AnimatedContent(
                        targetState = currentMonth,
                        transitionSpec = {
                            if (targetState > initialState) {
                                (slideInHorizontally { it / 3 } + fadeIn()) togetherWith
                                    (slideOutHorizontally { -it / 3 } + fadeOut())
                            } else {
                                (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith
                                    (slideOutHorizontally { it / 3 } + fadeOut())
                            }
                        },
                        label = "CalendarMonthSlide"
                    ) { monthToDraw ->
                        val firstDay = monthToDraw.atDay(1)
                        val startOffset = firstDay.dayOfWeek.value % 7 // Sun=0, Mon=1..Sat=6
                        val daysInMonth = monthToDraw.lengthOfMonth()
                        val totalCells = ((startOffset + daysInMonth + 6) / 7) * 7
                        val rows = totalCells / 7

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (r in 0 until rows) {
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    for (c in 0 until 7) {
                                        val cellIdx = r * 7 + c
                                        val dayNum = cellIdx - startOffset + 1
                                        if (dayNum in 1..daysInMonth) {
                                            val date = monthToDraw.atDay(dayNum)
                                            val epoch = date.toEpochDay()
                                            val dayRecs = recordsByDay[epoch].orEmpty()
                                            val dayExpenses = expensesByDay[epoch].orEmpty()
                                            val daySum = dayRecs.sumOf { it.count }
                                            val dayExpSum = dayExpenses.sumOf { it.amount }
                                            val topMember = dayRecs
                                                .groupBy { it.memberId }
                                                .maxByOrNull { (_, list) -> list.sumOf { it.count } }
                                                ?.key?.let { state.memberMap[it] }
                                            val isSelected = date == selectedDate
                                            val isToday = date == today

                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(66.dp)
                                                    .padding(2.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(
                                                        when {
                                                            isSelected -> MaterialTheme.colorScheme.primaryContainer
                                                            isToday -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                                            else -> Color.Transparent
                                                        }
                                                    )
                                                    .then(
                                                        if (isSelected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                                                        else Modifier
                                                    )
                                                    .clickable { selectedDate = date }
                                                    .padding(vertical = 3.dp),
                                                contentAlignment = Alignment.TopCenter
                                            ) {
                                                if (dayExpenses.isNotEmpty()) {
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .padding(top = 3.dp, end = 4.dp)
                                                            .size(6.dp)
                                                            .clip(CircleShape)
                                                            .background(MaterialTheme.colorScheme.tertiary)
                                                    )
                                                }
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Text(
                                                        text = "$dayNum",
                                                        fontSize = 11.sp,
                                                        fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal,
                                                        color = when {
                                                            isSelected -> MaterialTheme.colorScheme.primary
                                                            c == 0 -> Color(0xFFEF4444)
                                                            c == 6 -> Color(0xFF3B82F6)
                                                            else -> MaterialTheme.colorScheme.onSurface
                                                        }
                                                    )
                                                    if (daySum > 0) {
                                                        MemberAvatar(member = topMember, size = 24.dp, borderWidth = 1.5.dp)
                                                        Text(
                                                            text = "${daySum}張",
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            lineHeight = 10.sp
                                                        )
                                                    } else if (dayExpenses.isNotEmpty()) {
                                                        Icon(
                                                            Icons.Default.ConfirmationNumber,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.tertiary,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Text(
                                                            text = if (dayExpSum > 0) "${state.settings.currencySymbol}$dayExpSum" else "門票",
                                                            fontSize = 8.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.tertiary,
                                                            lineHeight = 10.sp,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }
                                            }
                                        } else {
                                            Spacer(modifier = Modifier.weight(1f).height(66.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Shortcut to HK地下偶像時間表
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://hkidolevent.vercel.app/")))
                        }
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Default.EventNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "HK地下偶像時間表",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "查看最新香港地下偶像 Live 活動與時間表",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "開啟 HK地下偶像時間表",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Selected Date Section Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = FormatUtils.dateWithWeekday(selectedDate.toEpochDay()),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (selectedDayRecords.isNotEmpty() || selectedDayExpenses.isNotEmpty()) {
                        val dCount = selectedDayRecords.sumOf { it.count }
                        val dCost = selectedDayRecords.sumOf { state.effectiveTotalCost(it) } +
                            selectedDayExpenses.sumOf { it.amount }
                        Text(
                            text = buildString {
                                if (dCount > 0) append("當日共 ${FormatUtils.number(dCount)} 張")
                                if (selectedDayExpenses.isNotEmpty()) {
                                    if (dCount > 0) append(" · ")
                                    append("${selectedDayExpenses.size} 筆門票/過數")
                                }
                                if (dCost > 0) append(" · ${FormatUtils.money(dCost, state.settings.currencySymbol)}")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { onAddExpenseForDate(selectedDate) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.ConfirmationNumber, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("門票/過數", style = MaterialTheme.typography.labelMedium)
                    }
                    FilledTonalButton(
                        onClick = { onAddDrinkForDate(selectedDate) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.LocalBar, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Drink收費", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        if (selectedDayRecords.isEmpty() && selectedDayExpenses.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "這天還沒有拍立得或門票紀錄",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 28.dp)
                    )
                }
            }
        } else {
            items(selectedDayExpenses, key = { "cal_exp_${it.id}" }) { exp ->
                DailyExpenseCard(
                    expense = exp,
                    currencySymbol = state.settings.currencySymbol,
                    onClick = { onEditExpense(exp) },
                    onPhotoClick = onPhotoClick
                )
            }
            items(selectedDayRecords, key = { "cal_rec_${it.id}" }) { rec ->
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
    }
}
