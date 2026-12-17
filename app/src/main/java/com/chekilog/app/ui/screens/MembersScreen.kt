package com.chekilog.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.chekilog.app.data.GroupEntity
import com.chekilog.app.data.MemberEntity
import com.chekilog.app.data.MemberSortMode
import com.chekilog.app.data.MemberViewMode
import com.chekilog.app.transfer.ImageStorageHelper
import com.chekilog.app.ui.ChekiUiState
import com.chekilog.app.ui.ChekiViewModel
import com.chekilog.app.ui.components.FormatUtils
import com.chekilog.app.ui.components.MemberAvatar
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private data class MemberComputedStats(
    val totalCount: Int = 0,
    val totalCost: Int = 0,
    val meetDays: Int = 0,
    val lastMetEpochDay: Long? = null
)

@Composable
fun MembersScreen(
    state: ChekiUiState,
    viewModel: ChekiViewModel,
    onAddRecordForMember: (Long) -> Unit
) {
    var subTab by remember { mutableStateOf(0) } // 0=成員, 1=團體, 2=同一人
    var searchQuery by remember { mutableStateOf("") }
    var editingMember by remember { mutableStateOf<MemberEntity?>(null) }
    var showCreateMember by remember { mutableStateOf(false) }
    var detailMember by remember { mutableStateOf<MemberEntity?>(null) }
    var editingGroup by remember { mutableStateOf<GroupEntity?>(null) }
    var showCreateGroup by remember { mutableStateOf(false) }
    var showCreateSamePerson by remember { mutableStateOf(false) }

    var showSortMenu by remember { mutableStateOf(false) }
    var showViewMenu by remember { mutableStateOf(false) }
    var isManualReordering by remember { mutableStateOf(false) }

    val viewMode = state.settings.memberViewMode
    val sortMode = state.settings.memberSortMode
    val pinFavorites = state.settings.pinFavoritesFirst

    val statsByMember = remember(
        state.records,
        state.members,
        state.categories,
        state.settings.defaultChekiPrice
    ) {
        state.records.groupBy { it.memberId }.mapValues { (_, list) ->
            MemberComputedStats(
                totalCount = list.sumOf { it.count },
                totalCost = list.sumOf { state.effectiveTotalCost(it) },
                meetDays = list.map { it.dateEpochDay }.toSet().size,
                lastMetEpochDay = list.maxOfOrNull { it.dateEpochDay }
            )
        }
    }

    val visibleMembers = remember(state.members) {
        state.members.filter { !it.isHidden }
    }

    val sortedMembers = remember(visibleMembers, statsByMember, sortMode, pinFavorites) {
        val baseComparator = when (sortMode) {
            MemberSortMode.CHEKI_DESC -> compareByDescending<MemberEntity> { statsByMember[it.id]?.totalCount ?: 0 }
                .thenByDescending { statsByMember[it.id]?.lastMetEpochDay ?: Long.MIN_VALUE }
                .thenBy { it.sortOrder }
            MemberSortMode.LAST_MET_DESC -> compareByDescending<MemberEntity> { statsByMember[it.id]?.lastMetEpochDay ?: Long.MIN_VALUE }
                .thenByDescending { statsByMember[it.id]?.totalCount ?: 0 }
                .thenBy { it.sortOrder }
            MemberSortMode.MEET_DAYS_DESC -> compareByDescending<MemberEntity> { statsByMember[it.id]?.meetDays ?: 0 }
                .thenByDescending { statsByMember[it.id]?.totalCount ?: 0 }
                .thenBy { it.sortOrder }
            MemberSortMode.MANUAL -> compareBy<MemberEntity> { it.sortOrder }.thenBy { it.id }
        }
        if (pinFavorites && sortMode != MemberSortMode.MANUAL) {
            visibleMembers.sortedWith(
                compareByDescending<MemberEntity> { it.isFavorite }
                    .then(baseComparator)
            )
        } else {
            visibleMembers.sortedWith(baseComparator)
        }
    }

    // Exit reorder mode if user leaves Manual sort or switches sub-tab
    LaunchedEffect(sortMode, subTab) {
        if (sortMode != MemberSortMode.MANUAL || subTab != 0) {
            isManualReordering = false
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Sub-tab switcher
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            listOf("成員 (${visibleMembers.size})", "團體 (${state.groups.size})", "同一人合併").forEachIndexed { idx, label ->
                SegmentedButton(
                    selected = subTab == idx,
                    onClick = { subTab = idx },
                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = 3),
                    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }

        when (subTab) {
            0 -> {
                if (isManualReordering) {
                    // Dedicated Drag-and-Drop Manual Reorder Mode
                    ManualReorderMemberList(
                        initialMembers = sortedMembers,
                        groupMap = state.groupMap,
                        statsByMember = statsByMember,
                        onSaveAndExit = { orderedIds ->
                            viewModel.saveMemberManualOrder(orderedIds)
                            isManualReordering = false
                            viewModel.showMessage("已儲存手動排列順序")
                        },
                        onCancel = { isManualReordering = false }
                    )
                } else {
                    // Search & Add Member Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("搜尋成員或團體...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = "清除")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalIconButton(
                            onClick = { showCreateMember = true },
                            modifier = Modifier.size(52.dp)
                        ) {
                            Icon(Icons.Default.PersonAdd, contentDescription = "新增成員")
                        }
                    }

                    // Display Mode & Sort Control Bar (foldable-friendly!)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Sort dropdown chip
                        Box {
                            FilterChip(
                                selected = true,
                                onClick = { showSortMenu = true },
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                trailingIcon = {
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                label = { Text(sortMode.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                MemberSortMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                mode.label,
                                                fontWeight = if (sortMode == mode) FontWeight.Bold else FontWeight.Normal,
                                                color = if (sortMode == mode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        leadingIcon = {
                                            if (sortMode == mode) {
                                                Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            }
                                        },
                                        onClick = {
                                            viewModel.prefs.setMemberSortMode(mode)
                                            showSortMenu = false
                                        }
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("最愛優先置頂") },
                                    leadingIcon = {
                                        Icon(
                                            if (pinFavorites) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                                            contentDescription = null,
                                            tint = if (pinFavorites) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    onClick = {
                                        viewModel.prefs.setPinFavoritesFirst(!pinFavorites)
                                        showSortMenu = false
                                    }
                                )
                            }
                        }

                        // View Mode dropdown chip
                        Box {
                            FilterChip(
                                selected = false,
                                onClick = { showViewMenu = true },
                                leadingIcon = {
                                    Icon(
                                        imageVector = when (viewMode) {
                                            MemberViewMode.SMALL_GRID -> Icons.Default.GridView
                                            MemberViewMode.MEDIUM_GRID -> Icons.Default.ViewModule
                                            MemberViewMode.DETAILED -> Icons.Default.ViewAgenda
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                trailingIcon = {
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                label = { Text(viewMode.label) }
                            )
                            DropdownMenu(expanded = showViewMenu, onDismissRequest = { showViewMenu = false }) {
                                MemberViewMode.entries.forEach { vm ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                vm.label,
                                                fontWeight = if (viewMode == vm) FontWeight.Bold else FontWeight.Normal,
                                                color = if (viewMode == vm) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = when (vm) {
                                                    MemberViewMode.SMALL_GRID -> Icons.Default.GridView
                                                    MemberViewMode.MEDIUM_GRID -> Icons.Default.ViewModule
                                                    MemberViewMode.DETAILED -> Icons.Default.ViewAgenda
                                                },
                                                contentDescription = null,
                                                tint = if (viewMode == vm) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        },
                                        onClick = {
                                            viewModel.prefs.setMemberViewMode(vm)
                                            showViewMenu = false
                                        }
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        // Quick button to enter Manual Drag Reorder when in Manual mode (or jump straight in!)
                        if (sortMode == MemberSortMode.MANUAL) {
                            FilledTonalButton(
                                onClick = { isManualReordering = true },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.DragHandle, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("調整順序", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    val filteredMembers = remember(sortedMembers, searchQuery, state.groupMap) {
                        if (searchQuery.isBlank()) sortedMembers
                        else sortedMembers.filter { m ->
                            m.name.contains(searchQuery, ignoreCase = true) ||
                                (m.groupId?.let { state.groupMap[it]?.name }?.contains(searchQuery, ignoreCase = true) == true)
                        }
                    }

                    // Responsive Adaptive Grid: utilizes Samsung Z Fold 6 wide inner screen beautifully!
                    val minCellWidth = when (viewMode) {
                        MemberViewMode.SMALL_GRID -> 104.dp   // Phone: 3 cols | Z Fold 6 unfolded: 5-6 cols
                        MemberViewMode.MEDIUM_GRID -> 162.dp  // Phone: 2 cols | Z Fold 6 unfolded: 3-4 cols
                        MemberViewMode.DETAILED -> 320.dp     // Phone: 1 col  | Z Fold 6 unfolded: 2 cols
                    }

                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = minCellWidth),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filteredMembers, key = { it.id }) { member ->
                            val group = member.groupId?.let { state.groupMap[it] }
                            val stats = statsByMember[member.id] ?: MemberComputedStats()

                            when (viewMode) {
                                MemberViewMode.SMALL_GRID -> MemberSmallTile(
                                    member = member,
                                    stats = stats,
                                    onClick = { detailMember = member }
                                )

                                MemberViewMode.MEDIUM_GRID -> MemberMediumCard(
                                    member = member,
                                    group = group,
                                    stats = stats,
                                    currencySymbol = state.settings.currencySymbol,
                                    onClick = { detailMember = member },
                                    onToggleFavorite = { viewModel.toggleFavorite(member) }
                                )

                                MemberViewMode.DETAILED -> MemberDetailedCard(
                                    member = member,
                                    group = group,
                                    stats = stats,
                                    currencySymbol = state.settings.currencySymbol,
                                    onClick = { detailMember = member },
                                    onToggleFavorite = { viewModel.toggleFavorite(member) }
                                )
                            }
                        }
                    }
                }
            }

            1 -> {
                // Groups List (responsive 2-col on Z Fold 6!)
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 320.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        FilledTonalButton(
                            onClick = { showCreateGroup = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.GroupAdd, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("新增團體", fontWeight = FontWeight.Bold)
                        }
                    }
                    items(state.groups, key = { it.id }) { group ->
                        val groupMembers = visibleMembers
                            .filter { it.groupId == group.id }
                            .sortedByDescending { statsByMember[it.id]?.totalCount ?: 0 }
                        val groupTotalCount = groupMembers.sumOf { statsByMember[it.id]?.totalCount ?: 0 }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { editingGroup = group }
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(group.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text(
                                            "${groupMembers.size} 位成員 · 共 ${FormatUtils.number(groupTotalCount)} 張",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(Icons.Default.Edit, contentDescription = "編輯團體", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                }
                                if (groupMembers.isNotEmpty()) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(groupMembers) { m ->
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                modifier = Modifier
                                                    .width(56.dp)
                                                    .clickable { detailMember = m }
                                            ) {
                                                MemberAvatar(member = m, size = 40.dp, borderWidth = 2.dp)
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    text = m.name,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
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

            2 -> {
                // Same Person Merge Management
                val sameGroups = remember(visibleMembers) {
                    visibleMembers
                        .filter { it.samePersonId != null }
                        .groupBy { it.samePersonId!! }
                        .entries
                        .sortedBy { it.key }
                }

                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("改名／移籍／兼任「同一人」合併", fontWeight = FontWeight.Bold)
                                Text(
                                    "將同一位偶像在不同團體或不同名義下的紀錄綁定在一起，統計排行與分享圖卡即可自動合算總張數與花費。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = { showCreateSamePerson = true },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Link, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("新增同一人合併組合")
                                }
                            }
                        }
                    }

                    if (sameGroups.isEmpty()) {
                        item {
                            Text(
                                "目前尚無同一人合併設定",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(24.dp)
                            )
                        }
                    } else {
                        items(sameGroups, key = { it.key }) { (sid, list) ->
                            val ordered = list.sortedBy { it.samePersonOrder }
                            val combinedCount = ordered.sumOf { statsByMember[it.id]?.totalCount ?: 0 }
                            val combinedCost = ordered.sumOf { statsByMember[it.id]?.totalCost ?: 0 }
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                tonalElevation = 1.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "合併組 #$sid · ${ordered.first().name}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = buildString {
                                                append("合計 ${FormatUtils.number(combinedCount)} 張")
                                                if (combinedCost > 0) append(" · ${FormatUtils.money(combinedCost, state.settings.currencySymbol)}")
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    ordered.forEach { m ->
                                        val gName = m.groupId?.let { state.groupMap[it]?.name }.orEmpty()
                                        val mCount = statsByMember[m.id]?.totalCount ?: 0
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            MemberAvatar(member = m, size = 36.dp, borderWidth = 2.dp)
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(m.name, fontWeight = FontWeight.SemiBold)
                                                Text(
                                                    "$gName · ${FormatUtils.number(mCount)} 張",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            TextButton(onClick = { viewModel.unlinkSamePerson(m.id) }) {
                                                Text("解除", color = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Detail Dialog
    detailMember?.let { m ->
        val freshMember = state.memberMap[m.id] ?: m
        MemberDetailDialog(
            member = freshMember,
            state = state,
            onDismiss = { detailMember = null },
            onEdit = {
                detailMember = null
                editingMember = freshMember
            },
            onHide = {
                detailMember = null
                viewModel.setMemberHidden(freshMember, true)
            },
            onAddRecord = {
                detailMember = null
                onAddRecordForMember(freshMember.id)
            }
        )
    }

    // Create / Edit Member Dialog
    if (showCreateMember || editingMember != null) {
        MemberEditorDialog(
            existing = editingMember,
            groups = state.groups,
            currencySymbol = state.settings.currencySymbol,
            onDismiss = {
                showCreateMember = false
                editingMember = null
            },
            onCreateGroup = { viewModel.saveGroup(it) },
            onDelete = editingMember?.let { target ->
                {
                    viewModel.deleteMember(target)
                    editingMember = null
                }
            },
            onSave = { saved ->
                viewModel.saveMember(saved)
                showCreateMember = false
                editingMember = null
            }
        )
    }

    // Create / Edit Group Dialog
    if (showCreateGroup || editingGroup != null) {
        GroupEditorDialog(
            existing = editingGroup,
            onDismiss = {
                showCreateGroup = false
                editingGroup = null
            },
            onDelete = editingGroup?.let { g ->
                {
                    viewModel.deleteGroup(g)
                    editingGroup = null
                }
            },
            onSave = { name ->
                viewModel.saveGroup(name, editingGroup)
                showCreateGroup = false
                editingGroup = null
            }
        )
    }

    // Create Same-Person Merge Dialog
    if (showCreateSamePerson) {
        SamePersonPickerDialog(
            members = visibleMembers,
            groupMap = state.groupMap,
            onDismiss = { showCreateSamePerson = false },
            onConfirm = { ids ->
                viewModel.linkSamePerson(ids)
                showCreateSamePerson = false
            }
        )
    }
}

@Composable
private fun MemberSmallTile(
    member: MemberEntity,
    stats: MemberComputedStats,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            MemberAvatar(member = member, size = 54.dp, borderWidth = 2.5.dp, showFavoriteBadge = true)
            Text(
                text = member.name,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Text(
                text = "${FormatUtils.number(stats.totalCount)} 張",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun MemberMediumCard(
    member: MemberEntity,
    group: GroupEntity?,
    stats: MemberComputedStats,
    currencySymbol: String,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.padding(12.dp)) {
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(28.dp)
            ) {
                Icon(
                    imageVector = if (member.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = "最愛",
                    tint = if (member.isFavorite) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                MemberAvatar(member = member, size = 62.dp, borderWidth = 3.dp, showFavoriteBadge = false)
                Text(
                    text = member.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = group?.name ?: "無團體",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${FormatUtils.number(stats.totalCount)} 張",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (stats.totalCost > 0) FormatUtils.money(stats.totalCost, currencySymbol) else "${stats.meetDays}天",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun MemberDetailedCard(
    member: MemberEntity,
    group: GroupEntity?,
    stats: MemberComputedStats,
    currencySymbol: String,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val shortDateFmt = remember { DateTimeFormatter.ofPattern("dd/MM/yyyy") }
    val lastMetLabel = remember(stats.lastMetEpochDay) {
        stats.lastMetEpochDay?.let { LocalDate.ofEpochDay(it).format(shortDateFmt) } ?: "—"
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MemberAvatar(member = member, size = 54.dp, borderWidth = 2.5.dp, showFavoriteBadge = true)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = member.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (member.samePersonId != null) {
                        Text(
                            text = "同一人",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(6.dp))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                if (group != null) {
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "見面 ${stats.meetDays} 天 · 最近 $lastMetLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${FormatUtils.number(stats.totalCount)} 張",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (stats.totalCost > 0) {
                    Text(
                        text = FormatUtils.money(stats.totalCost, currencySymbol),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (member.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = "最愛",
                    tint = if (member.isFavorite) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ManualReorderMemberList(
    initialMembers: List<MemberEntity>,
    groupMap: Map<Long, GroupEntity>,
    statsByMember: Map<Long, MemberComputedStats>,
    onSaveAndExit: (List<Long>) -> Unit,
    onCancel: () -> Unit
) {
    val workingList = remember(initialMembers) {
        mutableStateListOf<MemberEntity>().apply { addAll(initialMembers) }
    }
    var draggedId by remember { mutableStateOf<Long?>(null) }
    var dragOffsetY by remember { mutableStateOf(0f) }
    val density = LocalDensity.current
    val itemStepPx = with(density) { 68.dp.toPx() }
    val listState = rememberLazyListState()

    Column(modifier = Modifier.fillMaxSize()) {
        // Reorder action banner
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("手動調整排列順序", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                    Text("按住右側 ≡ 拖曳，或點 ↑ / 置頂 移動", style = MaterialTheme.typography.labelSmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onCancel) { Text("取消") }
                    Button(
                        onClick = { onSaveAndExit(workingList.map { it.id }) },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) { Text("完成", fontWeight = FontWeight.Bold) }
                }
            }
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(workingList, key = { _, m -> m.id }) { index, member ->
                val isDragged = draggedId == member.id
                val group = member.groupId?.let { groupMap[it] }
                val count = statsByMember[member.id]?.totalCount ?: 0

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isDragged) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    tonalElevation = if (isDragged) 6.dp else 1.dp,
                    shadowElevation = if (isDragged) 8.dp else 0.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isDragged) 1f else 0f)
                        .graphicsLayer {
                            if (isDragged) {
                                translationY = dragOffsetY
                                scaleX = 1.02f
                                scaleY = 1.02f
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(28.dp),
                            textAlign = TextAlign.Center
                        )
                        MemberAvatar(member = member, size = 40.dp, borderWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(member.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                buildString {
                                    if (group != null) append("${group.name} · ")
                                    append("${FormatUtils.number(count)} 張")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Move to top button
                        if (index > 0) {
                            IconButton(
                                onClick = {
                                    val item = workingList.removeAt(index)
                                    workingList.add(0, item)
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.VerticalAlignTop, contentDescription = "移到最頂", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = {
                                    val item = workingList.removeAt(index)
                                    workingList.add(index - 1, item)
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "上移", modifier = Modifier.size(20.dp))
                            }
                        }
                        if (index < workingList.lastIndex) {
                            IconButton(
                                onClick = {
                                    val item = workingList.removeAt(index)
                                    workingList.add(index + 1, item)
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "下移", modifier = Modifier.size(20.dp))
                            }
                        }

                        // Drag Handle
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .pointerInput(member.id) {
                                    detectDragGestures(
                                        onDragStart = {
                                            draggedId = member.id
                                            dragOffsetY = 0f
                                        },
                                        onDragEnd = {
                                            draggedId = null
                                            dragOffsetY = 0f
                                        },
                                        onDragCancel = {
                                            draggedId = null
                                            dragOffsetY = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetY += dragAmount.y
                                            val curIdx = workingList.indexOfFirst { it.id == member.id }
                                            if (curIdx >= 0) {
                                                if (dragOffsetY > itemStepPx * 0.65f && curIdx < workingList.lastIndex) {
                                                    val item = workingList.removeAt(curIdx)
                                                    workingList.add(curIdx + 1, item)
                                                    dragOffsetY -= itemStepPx
                                                } else if (dragOffsetY < -itemStepPx * 0.65f && curIdx > 0) {
                                                    val item = workingList.removeAt(curIdx)
                                                    workingList.add(curIdx - 1, item)
                                                    dragOffsetY += itemStepPx
                                                }
                                            }
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.DragHandle,
                                contentDescription = "拖曳移動",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemberDetailDialog(
    member: MemberEntity,
    state: ChekiUiState,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onHide: () -> Unit,
    onAddRecord: () -> Unit
) {
    var showHideConfirm by remember { mutableStateOf(false) }
    val linkedMembers = remember(member, state.members) {
        if (member.samePersonId != null) {
            state.members.filter { it.samePersonId == member.samePersonId && !it.isHidden }
        } else listOf(member)
    }
    var includeSamePerson by remember { mutableStateOf(linkedMembers.size > 1) }

    val targetIds = remember(includeSamePerson, linkedMembers, member) {
        if (includeSamePerson) linkedMembers.map { it.id }.toSet() else setOf(member.id)
    }
    val recs = remember(state.records, targetIds) {
        state.records.filter { it.memberId in targetIds }
    }
    val totalCount = recs.sumOf { it.count }
    val totalCost = recs.sumOf { state.effectiveTotalCost(it) }
    val activeDays = recs.map { it.dateEpochDay }.toSet().size
    val firstDay = recs.minOfOrNull { it.dateEpochDay }
    val lastDay = recs.maxOfOrNull { it.dateEpochDay }
    val daysSinceFirst = firstDay?.let {
        ChronoUnit.DAYS.between(LocalDate.ofEpochDay(it), LocalDate.now()).coerceAtLeast(0)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MemberAvatar(member = member, size = 56.dp, borderWidth = 3.dp, showFavoriteBadge = true)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(member.name, fontWeight = FontWeight.Bold)
                    member.groupId?.let { state.groupMap[it]?.name }?.let { g ->
                        Text(g, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(onClick = { showHideConfirm = true }) {
                    Icon(
                        Icons.Default.VisibilityOff,
                        contentDescription = "典藏隱藏此成員",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "編輯成員")
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (linkedMembers.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("合算同一人紀錄 (${linkedMembers.joinToString(" / ") { it.name }})", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(checked = includeSamePerson, onCheckedChange = { includeSamePerson = it })
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatMiniTile("總張數", "${FormatUtils.number(totalCount)} 張", Modifier.weight(1f))
                    StatMiniTile("見面天數", "$activeDays 天", Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatMiniTile(
                        "累積花費",
                        if (totalCost > 0) FormatUtils.money(totalCost, state.settings.currencySymbol) else "—",
                        Modifier.weight(1f)
                    )
                    StatMiniTile(
                        "初見至今",
                        if (daysSinceFirst != null) "${daysSinceFirst + 1} 天" else "尚無紀錄",
                        Modifier.weight(1f)
                    )
                }

                if (firstDay != null) {
                    Text(
                        text = "首次紀錄：${FormatUtils.dateWithWeekday(firstDay)}" +
                            (lastDay?.let { "\n最近見面：${FormatUtils.dateWithWeekday(it)}" }.orEmpty()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onAddRecord) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("新增紀錄")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("關閉") }
        }
    )

    if (showHideConfirm) {
        AlertDialog(
            onDismissRequest = { showHideConfirm = false },
            title = { Text("典藏隱藏「${member.name}」？") },
            text = {
                Text("隱藏後，此成員將不再顯示於首頁、日曆、成員清單、統計排行與分享圖卡中。\n\n總 Cheki 張數與累積花費不會扣掉，隨時可在「設定 → 典藏／隱藏成員管理」中恢復顯示。")
            },
            confirmButton = {
                Button(onClick = {
                    showHideConfirm = false
                    onHide()
                }) { Text("確認隱藏") }
            },
            dismissButton = {
                TextButton(onClick = { showHideConfirm = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun StatMiniTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(2.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun MemberEditorDialog(
    existing: MemberEntity?,
    groups: List<GroupEntity>,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onCreateGroup: (String) -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (MemberEntity) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var selectedGroupId by remember { mutableStateOf(existing?.groupId) }
    var red by remember { mutableStateOf(existing?.red ?: 236) }
    var green by remember { mutableStateOf(existing?.green ?: 72) }
    var blue by remember { mutableStateOf(existing?.blue ?: 153) }
    var imagePath by remember { mutableStateOf(existing?.imagePath) }
    var defaultPriceText by remember {
        mutableStateOf(if ((existing?.defaultUnitPrice ?: 0) > 0) existing!!.defaultUnitPrice.toString() else "")
    }
    var hashtag by remember { mutableStateOf(existing?.hashtag.orEmpty()) }
    var isFavorite by remember { mutableStateOf(existing?.isFavorite ?: false) }
    var isHidden by remember { mutableStateOf(existing?.isHidden ?: false) }
    var showGroupMenu by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                ImageStorageHelper.importImageFromUri(context, uri, maxDimension = 720)?.let {
                    imagePath = it
                }
            }
        }
    }

    val presetColors = listOf(
        Triple(236, 72, 153),  // Pink
        Triple(239, 68, 68),   // Red
        Triple(249, 115, 22),  // Orange
        Triple(234, 179, 8),   // Yellow
        Triple(76, 175, 80),   // Green
        Triple(20, 184, 166),  // Mint
        Triple(14, 165, 233),  // Light Blue
        Triple(37, 99, 235),   // Blue
        Triple(139, 92, 246),  // Purple
        Triple(224, 224, 224), // White/Silver
        Triple(39, 39, 42)     // Black
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (existing != null) "編輯成員" else "新增成員")
                if (onDelete != null) {
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "刪除", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Avatar picker
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(modifier = Modifier.clickable {
                            avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }) {
                            MemberAvatar(
                                member = MemberEntity(
                                    name = name.ifBlank { "?" },
                                    red = red,
                                    green = green,
                                    blue = blue,
                                    imagePath = imagePath
                                ),
                                size = 76.dp,
                                borderWidth = 3.dp
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("點擊更換頭像", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("成員名稱 *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                // Group selector
                Box {
                    val currentGroupName = groups.find { it.id == selectedGroupId }?.name ?: "無所屬團體"
                    OutlinedButton(
                        onClick = { showGroupMenu = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("團體：$currentGroupName", modifier = Modifier.weight(1f))
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(expanded = showGroupMenu, onDismissRequest = { showGroupMenu = false }) {
                        DropdownMenuItem(text = { Text("無所屬團體") }, onClick = {
                            selectedGroupId = null
                            showGroupMenu = false
                        })
                        groups.forEach { g ->
                            DropdownMenuItem(text = { Text(g.name) }, onClick = {
                                selectedGroupId = g.id
                                showGroupMenu = false
                            })
                        }
                    }
                }

                // Oshi Color Picker
                Text("應援色", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(presetColors) { (r, g, b) ->
                        val selected = red == r && green == g && blue == b
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(r / 255f, g / 255f, b / 255f))
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Gray.copy(alpha = 0.4f),
                                    shape = CircleShape
                                )
                                .clickable { red = r; green = g; blue = b }
                        )
                    }
                }

                OutlinedTextField(
                    value = defaultPriceText,
                    onValueChange = { defaultPriceText = it.filter { c -> c.isDigit() } },
                    label = { Text("個人專屬單張價 ($currencySymbol，留空則套用預設)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    value = hashtag,
                    onValueChange = { hashtag = it },
                    label = { Text("應援 Hashtag（選填）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("設為最愛置頂")
                    Switch(checked = isFavorite, onCheckedChange = { isFavorite = it })
                }

                if (existing != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("典藏／隱藏此成員（黑名單）")
                            Text(
                                "隱藏可見紀錄，但保留總張數與花費",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = isHidden, onCheckedChange = { isHidden = it })
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    val base = existing ?: MemberEntity(name = name.trim())
                    onSave(
                        base.copy(
                            name = name.trim(),
                            groupId = selectedGroupId,
                            red = red,
                            green = green,
                            blue = blue,
                            imagePath = imagePath,
                            defaultUnitPrice = defaultPriceText.toIntOrNull() ?: 0,
                            hashtag = hashtag.trim().takeIf { it.isNotEmpty() },
                            isFavorite = isFavorite,
                            isHidden = isHidden
                        )
                    )
                }
            ) { Text("儲存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )

    if (showDeleteConfirm && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("刪除成員「${existing?.name}」？") },
            text = { Text("這將會同時刪除此成員的所有拍立得紀錄。") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete()
                }) { Text("刪除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun GroupEditorDialog(
    existing: GroupEntity?,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (String) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing != null) "編輯團體" else "新增團體") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("團體名稱") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(enabled = name.isNotBlank(), onClick = { onSave(name.trim()) }) { Text("儲存") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("刪除", color = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        }
    )
}

@Composable
private fun SamePersonPickerDialog(
    members: List<MemberEntity>,
    groupMap: Map<Long, GroupEntity>,
    onDismiss: () -> Unit,
    onConfirm: (List<Long>) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val selectedIds = remember { mutableStateListOf<Long>() }
    val filtered = remember(members, query) {
        if (query.isBlank()) members
        else members.filter { m ->
            m.name.contains(query, ignoreCase = true) ||
                (m.groupId?.let { groupMap[it]?.name }?.contains(query, ignoreCase = true) == true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("選擇要合併為同一人的成員 (至少 2 位)") },
        text = {
            Column(modifier = Modifier.heightIn(max = 420.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜尋成員或團體...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(filtered, key = { it.id }) { m ->
                        val checked = m.id in selectedIds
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
                            Checkbox(checked = checked, onCheckedChange = {
                                if (checked) selectedIds.remove(m.id) else selectedIds.add(m.id)
                            })
                            MemberAvatar(member = m, size = 34.dp, borderWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(m.name, fontWeight = FontWeight.SemiBold)
                                m.groupId?.let { groupMap[it]?.name }?.let { g ->
                                    Text(g, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(enabled = selectedIds.size >= 2, onClick = { onConfirm(selectedIds.toList()) }) {
                Text("合併 (${selectedIds.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
