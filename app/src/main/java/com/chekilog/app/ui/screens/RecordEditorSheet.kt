package com.chekilog.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.chekilog.app.data.*
import com.chekilog.app.transfer.ImageStorageHelper
import com.chekilog.app.ui.ChekiUiState
import com.chekilog.app.ui.components.FormatUtils
import com.chekilog.app.ui.components.MemberAvatar
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordEditorDialog(
    state: ChekiUiState,
    editingRecord: ChekiRecordEntity? = null,
    initialDate: LocalDate = LocalDate.now(),
    initialMemberId: Long? = null,
    onDismiss: () -> Unit,
    onDelete: ((ChekiRecordEntity) -> Unit)? = null,
    onDeleteEvent: ((EventEntity) -> Unit)? = null,
    onSave: (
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
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedDate by remember {
        mutableStateOf(
            editingRecord?.let { LocalDate.ofEpochDay(it.dateEpochDay) } ?: initialDate
        )
    }
    var selectedMemberId by remember {
        mutableStateOf(
            editingRecord?.memberId ?: initialMemberId ?: state.members.firstOrNull { !it.isHidden }?.id ?: state.members.firstOrNull()?.id
        )
    }
    var selectedCategoryId by remember {
        mutableStateOf(
            editingRecord?.categoryId ?: state.categories.firstOrNull()?.id
        )
    }
    var count by remember { mutableStateOf(editingRecord?.count ?: 1) }

    val fallbackPrice = state.fallbackUnitPrice(selectedMemberId, selectedCategoryId)
    val fallbackSourceLabel = remember(selectedMemberId, selectedCategoryId, state.memberMap, state.categoryMap, state.settings.defaultChekiPrice) {
        val mPrice = selectedMemberId?.let { state.memberMap[it]?.defaultUnitPrice } ?: 0
        val cPrice = selectedCategoryId?.let { state.categoryMap[it]?.defaultUnitPrice } ?: 0
        when {
            mPrice > 0 -> "成員專屬價"
            cPrice > 0 -> "分類預設價"
            else -> "全域預設價"
        }
    }

    // Blank = follow default (stored as 0); "0" = explicitly free (stored as -1); >0 = custom per-day override
    var unitPriceText by remember {
        val initStr = when {
            editingRecord == null -> ""
            editingRecord.unitPrice < 0 -> "0"
            editingRecord.unitPrice > 0 -> editingRecord.unitPrice.toString()
            else -> ""
        }
        mutableStateOf(initStr)
    }
    var extraCostText by remember {
        val initExtra = editingRecord?.extraCost ?: 0
        mutableStateOf(if (initExtra > 0) initExtra.toString() else "")
    }
    var eventName by remember {
        mutableStateOf(editingRecord?.eventId?.let { state.eventMap[it]?.name }.orEmpty())
    }
    var hallName by remember {
        mutableStateOf(editingRecord?.hallId?.let { state.hallMap[it]?.name }.orEmpty())
    }
    var memo by remember { mutableStateOf(editingRecord?.memo.orEmpty()) }
    var photoPaths by remember {
        mutableStateOf<List<String>>(
            editingRecord?.let { rec -> state.photosByRecord[rec.id]?.map { it.imagePath } }.orEmpty()
        )
    }

    var showDatePicker by remember { mutableStateOf(false) }
    var showMemberPicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 6)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val imported = uris.mapNotNull { ImageStorageHelper.importImageFromUri(context, it) }
                photoPaths = (photoPaths + imported).take(8)
            }
        }
    }

    val parsedOverride = unitPriceText.toIntOrNull()
    val effectiveUnitPrice = when {
        unitPriceText.isBlank() -> fallbackPrice
        parsedOverride == 0 -> 0
        parsedOverride != null && parsedOverride > 0 -> parsedOverride
        else -> fallbackPrice
    }
    val unitPriceToSave = when {
        unitPriceText.isBlank() -> 0
        parsedOverride == 0 -> -1
        parsedOverride != null && parsedOverride > 0 -> parsedOverride
        else -> 0
    }
    val extraCost = extraCostText.toIntOrNull() ?: 0
    val computedTotal = count * effectiveUnitPrice + extraCost
    val selectedMember = selectedMemberId?.let { state.memberMap[it] }

    // Same-day LiveHouse quick suggestion
    val sameDayHallName = remember(selectedDate, state.records, state.hallMap) {
        val day = selectedDate.toEpochDay()
        state.records
            .firstOrNull { it.dateEpochDay == day && it.hallId != null }
            ?.hallId
            ?.let { state.hallMap[it]?.name }
            ?.takeIf { it.isNotBlank() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (editingRecord != null) "編輯拍立得紀錄" else "新增拍立得紀錄",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (editingRecord != null && onDelete != null) {
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "刪除", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            // Date selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(FormatUtils.dateWithWeekday(selectedDate.toEpochDay()))
                }
                FilterChip(
                    selected = selectedDate == LocalDate.now(),
                    onClick = { selectedDate = LocalDate.now() },
                    label = { Text("今天") }
                )
                FilterChip(
                    selected = selectedDate == LocalDate.now().minusDays(1),
                    onClick = { selectedDate = LocalDate.now().minusDays(1) },
                    label = { Text("昨天") }
                )
            }

            // Member selector
            Text("成員", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showMemberPicker = true },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectedMember != null) {
                        MemberAvatar(member = selectedMember, size = 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(selectedMember.name, fontWeight = FontWeight.Bold)
                            selectedMember.groupId?.let { state.groupMap[it]?.name }?.let { gName ->
                                Text(gName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    } else {
                        Icon(Icons.Default.PersonAdd, contentDescription = null)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            if (state.members.isEmpty()) "尚未建立成員，請先到「成員」頁新增或匯入備份" else "請選擇成員",
                            modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null)
                }
            }

            // Category chips
            if (state.categories.isNotEmpty()) {
                Text("分類", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.categories) { cat ->
                        FilterChip(
                            selected = selectedCategoryId == cat.id,
                            onClick = { selectedCategoryId = cat.id },
                            label = {
                                Text(
                                    if (cat.defaultUnitPrice > 0) "${cat.name} (${state.settings.currencySymbol}${cat.defaultUnitPrice})"
                                    else cat.name
                                )
                            }
                        )
                    }
                }
            }

            // Count stepper + quick add chips
            Text("拍攝張數", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalIconButton(onClick = { if (count > 1) count-- }) {
                        Icon(Icons.Default.Remove, contentDescription = "減一張")
                    }
                    Text(
                        text = "$count 張",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    FilledTonalIconButton(onClick = { count++ }) {
                        Icon(Icons.Default.Add, contentDescription = "加一張")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(2, 3, 5, 10).forEach { n ->
                        SuggestionChip(
                            onClick = { count = n },
                            label = { Text("×$n") }
                        )
                    }
                }
            }

            // Pricing & Spending (with per-day independent override!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("花費金額", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (unitPriceText.isBlank()) {
                            "目前套用$fallbackSourceLabel：${state.settings.currencySymbol}$fallbackPrice / 張"
                        } else if (parsedOverride == 0) {
                            "此筆紀錄已設為免費 (${state.settings.currencySymbol}0)"
                        } else {
                            "此日獨立單價：${state.settings.currencySymbol}$effectiveUnitPrice / 張"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "小計 ${FormatUtils.money(computedTotal, state.settings.currencySymbol)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = unitPriceText,
                    onValueChange = { unitPriceText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("此日單張價 (${state.settings.currencySymbol})") },
                    placeholder = { Text("預設 $fallbackPrice") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    trailingIcon = {
                        if (unitPriceText.isNotEmpty()) {
                            IconButton(onClick = { unitPriceText = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "恢復預設", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    value = extraCostText,
                    onValueChange = { extraCostText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("額外花費 (門票/周邊)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                )
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    FilterChip(
                        selected = unitPriceText.isBlank(),
                        onClick = { unitPriceText = "" },
                        label = { Text("預設 ${state.settings.currencySymbol}$fallbackPrice") }
                    )
                }
                items(listOf(80, 100, 120, 0).filter { it != fallbackPrice }) { preset ->
                    val label = if (preset == 0) "無料 ${state.settings.currencySymbol}0" else "${state.settings.currencySymbol}$preset"
                    FilterChip(
                        selected = unitPriceText == preset.toString(),
                        onClick = { unitPriceText = preset.toString() },
                        label = { Text(label) }
                    )
                }
            }

            // LiveHouse / Venue (with persistent saved venue chips!)
            OutlinedTextField(
                value = hallName,
                onValueChange = { hallName = it },
                label = { Text("場地 / LiveHouse（會自動記下常用場地）") },
                trailingIcon = {
                    if (hallName.isNotEmpty()) {
                        IconButton(onClick = { hallName = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "清除", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )
            val savedHalls = remember(state.halls, hallName) {
                if (hallName.isBlank()) state.halls
                else state.halls.filter { it.name.contains(hallName, ignoreCase = true) }
            }
            if (sameDayHallName != null || savedHalls.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (sameDayHallName != null && sameDayHallName != hallName) {
                        item(key = "sameday_hall") {
                            AssistChip(
                                onClick = { hallName = sameDayHallName },
                                leadingIcon = { Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("沿用當日：$sameDayHallName") }
                            )
                        }
                    }
                    items(savedHalls, key = { it.id }) { h ->
                        val isSelected = hallName.equals(h.name, ignoreCase = true)
                        FilterChip(
                            selected = isSelected,
                            onClick = { hallName = if (isSelected) "" else h.name },
                            leadingIcon = if (isSelected) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            label = { Text(h.name) }
                        )
                    }
                }
            }

            // Event Name (optional, with removable chips!)
            OutlinedTextField(
                value = eventName,
                onValueChange = { eventName = it },
                label = { Text("活動名稱（選填）") },
                trailingIcon = {
                    if (eventName.isNotEmpty()) {
                        IconButton(onClick = { eventName = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "清除", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )
            if (state.events.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(state.events.take(8), key = { it.id }) { ev ->
                        InputChip(
                            selected = eventName.equals(ev.name, ignoreCase = true),
                            onClick = { eventName = if (eventName == ev.name) "" else ev.name },
                            label = { Text(ev.name) },
                            trailingIcon = if (onDeleteEvent != null) {
                                {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "清除此活動",
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable {
                                                if (eventName == ev.name) eventName = ""
                                                onDeleteEvent(ev)
                                            }
                                    )
                                }
                            } else null
                        )
                    }
                }
            }

            // Memo
            OutlinedTextField(
                value = memo,
                onValueChange = { memo = it },
                label = { Text("備註 / Repo 心得（選填）") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            // Photos
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("拍立得照片 (${photoPaths.size}/8)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                TextButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                ) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("從相簿加入")
                }
            }
            if (photoPaths.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(photoPaths) { path ->
                        Box(modifier = Modifier.size(80.dp)) {
                            AsyncImage(
                                model = File(path),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            IconButton(
                                onClick = { photoPaths = photoPaths.filterNot { it == path } },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(24.dp)
                                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "移除", tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }

            // Save button
            Button(
                onClick = {
                    val mid = selectedMemberId ?: return@Button
                    onSave(
                        selectedDate,
                        mid,
                        count,
                        unitPriceToSave,
                        extraCost,
                        selectedCategoryId,
                        eventName,
                        hallName,
                        memo,
                        photoPaths
                    )
                },
                enabled = selectedMemberId != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.Check, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (editingRecord != null) "儲存變更" else "新增紀錄", fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { ms ->
                        selectedDate = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    showDatePicker = false
                }) { Text("確定") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("取消") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showMemberPicker) {
        MemberPickerDialog(
            members = state.members.filter { !it.isHidden },
            groupMap = state.groupMap,
            selectedId = selectedMemberId,
            onDismiss = { showMemberPicker = false },
            onSelect = { m ->
                selectedMemberId = m.id
                showMemberPicker = false
            }
        )
    }

    if (showDeleteConfirm && editingRecord != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("確定要刪除這筆紀錄嗎？") },
            text = { Text("刪除後將無法復原。") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete(editingRecord)
                }) { Text("刪除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
            }
        )
    }
}

@Composable
fun MemberPickerDialog(
    members: List<MemberEntity>,
    groupMap: Map<Long, GroupEntity>,
    selectedId: Long?,
    onDismiss: () -> Unit,
    onSelect: (MemberEntity) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(members, query) {
        if (query.isBlank()) members
        else members.filter { m ->
            m.name.contains(query, ignoreCase = true) ||
                (m.groupId?.let { groupMap[it]?.name }?.contains(query, ignoreCase = true) == true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("選擇成員") },
        text = {
            Column(modifier = Modifier.heightIn(max = 420.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜尋成員或團體...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(10.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(filtered, key = { it.id }) { m ->
                        val isSelected = m.id == selectedId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                    else Color.Transparent
                                )
                                .clickable { onSelect(m) }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MemberAvatar(member = m, size = 40.dp, showFavoriteBadge = true)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(m.name, fontWeight = FontWeight.SemiBold)
                                m.groupId?.let { groupMap[it]?.name }?.let { g ->
                                    Text(g, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (isSelected) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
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
