package com.chekilog.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import com.chekilog.app.data.DailyExpenseEntity
import com.chekilog.app.transfer.ImageStorageHelper
import com.chekilog.app.ui.ChekiUiState
import com.chekilog.app.ui.components.FormatUtils
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailyExpenseEditorDialog(
    state: ChekiUiState,
    editingExpense: DailyExpenseEntity? = null,
    initialDate: LocalDate = LocalDate.now(),
    initialTitle: String = "門票",
    initialAmount: Int = 0,
    onDismiss: () -> Unit,
    onDelete: ((DailyExpenseEntity) -> Unit)? = null,
    onPhotoClick: (String) -> Unit = {},
    onSave: (
        date: LocalDate,
        title: String,
        amount: Int,
        receiptPaths: List<String>,
        note: String
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedDate by remember {
        mutableStateOf(
            editingExpense?.let { LocalDate.ofEpochDay(it.dateEpochDay) } ?: initialDate
        )
    }
    var title by remember { mutableStateOf(editingExpense?.title ?: initialTitle) }
    var amountText by remember {
        val initAmt = editingExpense?.amount ?: initialAmount
        mutableStateOf(if (initAmt > 0) initAmt.toString() else "")
    }
    var note by remember { mutableStateOf(editingExpense?.note.orEmpty()) }
    var receiptPaths by remember {
        mutableStateOf<List<String>>(editingExpense?.receiptPathList.orEmpty())
    }

    var showDatePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val receiptPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 4)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val imported = uris.mapNotNull { ImageStorageHelper.importImageFromUri(context, it) }
                receiptPaths = (receiptPaths + imported).take(4)
            }
        }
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.ConfirmationNumber, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                    Text(
                        text = if (editingExpense != null) "編輯門票／過數紀錄" else "記下門票／過數紀錄",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (editingExpense != null && onDelete != null) {
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "刪除", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            // Date selector (supports past, today, and future dates!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(FormatUtils.dateWithWeekday(selectedDate.toEpochDay()), fontWeight = FontWeight.SemiBold)
                }
                if (selectedDate != LocalDate.now()) {
                    TextButton(onClick = { selectedDate = LocalDate.now() }) { Text("今天") }
                }
            }

            // Quick title presets
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("消費項目", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("門票", "Drink收費", "VIP 門票", "預售票", "物販 / 周邊", "其他活動費")) { preset ->
                        FilterChip(
                            selected = title == preset,
                            onClick = {
                                title = preset
                                if (preset == "Drink收費" && amountText.isBlank()) {
                                    amountText = "20"
                                }
                            },
                            label = { Text(preset) }
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("項目名稱（可自訂活動或票種）") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Ticket price
            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it.filter { ch -> ch.isDigit() } },
                label = { Text("門票／過數金額 (${state.settings.currencySymbol})") },
                placeholder = { Text("例如：380") },
                leadingIcon = { Icon(Icons.Default.Payments, contentDescription = null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Transfer receipt images upload
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("過數紀錄截圖 (${receiptPaths.size}/4)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    FilledTonalButton(
                        onClick = {
                            receiptPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("上傳過數圖")
                    }
                }
                if (receiptPaths.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(receiptPaths) { path ->
                            Box(modifier = Modifier.size(92.dp)) {
                                AsyncImage(
                                    model = File(path),
                                    contentDescription = "過數截圖",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(14.dp))
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                                        .clickable { onPhotoClick(path) }
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.65f))
                                        .clickable { receiptPaths = receiptPaths - path },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "移除",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        "可上傳 FPS 轉數快、PayMe 或銀行轉帳截圖方便日後查閱（會一併計入消費）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Note
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("備註（例如：轉數快／PayMe／番號／同行朋友）") },
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Save button
            val parsedAmount = amountText.toIntOrNull() ?: 0
            Button(
                onClick = {
                    onSave(selectedDate, title, parsedAmount, receiptPaths, note)
                    onDismiss()
                },
                enabled = parsedAmount > 0 || receiptPaths.isNotEmpty() || title.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(
                    text = if (editingExpense != null) "儲存變更" else "記下此筆花費",
                    fontWeight = FontWeight.Bold
                )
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

    if (showDeleteConfirm && editingExpense != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("刪除門票／過數紀錄？") },
            text = { Text("確定要刪除這筆「${editingExpense.title} (${FormatUtils.money(editingExpense.amount, state.settings.currencySymbol)})」嗎？") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(editingExpense)
                    showDeleteConfirm = false
                    onDismiss()
                }) {
                    Text("刪除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
            }
        )
    }
}
