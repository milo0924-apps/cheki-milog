package com.chekilog.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.chekilog.app.data.*
import java.io.File
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

object FormatUtils {
    private val numFmt = NumberFormat.getNumberInstance(Locale.US)
    private val dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    fun number(n: Int): String = numFmt.format(n)

    fun money(amount: Int, symbol: String): String = "$symbol${numFmt.format(amount)}"

    fun dateWithWeekday(epochDay: Long): String {
        val d = LocalDate.ofEpochDay(epochDay)
        val wd = when (d.dayOfWeek) {
            DayOfWeek.MONDAY -> "一"
            DayOfWeek.TUESDAY -> "二"
            DayOfWeek.WEDNESDAY -> "三"
            DayOfWeek.THURSDAY -> "四"
            DayOfWeek.FRIDAY -> "五"
            DayOfWeek.SATURDAY -> "六"
            DayOfWeek.SUNDAY -> "日"
        }
        return "${d.format(dateFmt)} ($wd)"
    }

    fun memberColor(member: MemberEntity?): Color {
        if (member == null) return Color(0xFFEC4899)
        return Color(
            red = member.red.coerceIn(0, 255) / 255f,
            green = member.green.coerceIn(0, 255) / 255f,
            blue = member.blue.coerceIn(0, 255) / 255f
        )
    }

    fun memberColorInt(member: MemberEntity?): Int {
        if (member == null) return android.graphics.Color.rgb(236, 72, 153)
        return android.graphics.Color.rgb(
            member.red.coerceIn(0, 255),
            member.green.coerceIn(0, 255),
            member.blue.coerceIn(0, 255)
        )
    }
}

@Composable
fun MemberAvatar(
    member: MemberEntity?,
    size: Dp = 46.dp,
    borderWidth: Dp = 2.5.dp,
    showFavoriteBadge: Boolean = false
) {
    val oshiColor = FormatUtils.memberColor(member)
    val imageFile = member?.imagePath?.let { File(it) }?.takeIf { it.exists() }

    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        if (imageFile != null) {
            AsyncImage(
                model = imageFile,
                contentDescription = member.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .border(borderWidth, oshiColor, CircleShape)
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(oshiColor.copy(alpha = 0.2f))
                    .border(borderWidth, oshiColor, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = member?.name?.take(1) ?: "?",
                    color = oshiColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.4f).sp
                )
            }
        }
        if (showFavoriteBadge && member?.isFavorite == true) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF59E0B))
                    .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(10.dp)
                )
            }
        }
    }
}

@Composable
fun RecordCard(
    record: ChekiRecordEntity,
    member: MemberEntity?,
    group: GroupEntity?,
    category: CategoryEntity?,
    event: EventEntity?,
    hall: HallEntity?,
    photos: List<ChekiPhotoEntity>,
    currencySymbol: String,
    effectiveTotalCost: Int,
    effectiveUnitPrice: Int,
    onClick: () -> Unit,
    onPhotoClick: (String) -> Unit
) {
    val oshiColor = FormatUtils.memberColor(member)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MemberAvatar(member = member, size = 48.dp, borderWidth = 2.5.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = member?.name ?: "未知成員",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (group != null) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = group.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .background(
                                        MaterialTheme.colorScheme.surfaceVariant,
                                        RoundedCornerShape(6.dp)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (category != null) {
                            Text(
                                text = category.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = oshiColor,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .background(oshiColor.copy(alpha = 0.13f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (event != null && event.name.isNotBlank()) {
                            Text(
                                text = event.name,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (hall != null && hall.name.isNotBlank()) {
                            Text(
                                text = "@${hall.name}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "×${record.count}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (effectiveTotalCost > 0) {
                        val costLabel = if (record.unitPrice > 0) {
                            "${FormatUtils.money(effectiveTotalCost, currencySymbol)} (${currencySymbol}$effectiveUnitPrice)"
                        } else {
                            FormatUtils.money(effectiveTotalCost, currencySymbol)
                        }
                        Text(
                            text = costLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (record.unitPrice > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium
                        )
                    } else if (record.unitPrice < 0) {
                        Text(
                            text = "免費 ${currencySymbol}0",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (record.memo.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = record.memo,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            RoundedCornerShape(10.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            if (photos.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(photos) { photo ->
                        val f = File(photo.imagePath)
                        if (f.exists()) {
                            AsyncImage(
                                model = f,
                                contentDescription = "拍立得照片",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onPhotoClick(photo.imagePath) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DailyExpenseCard(
    expense: DailyExpenseEntity,
    currencySymbol: String,
    onClick: () -> Unit,
    onPhotoClick: (String) -> Unit
) {
    val accent = MaterialTheme.colorScheme.tertiary
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (expense.title.contains("drink", ignoreCase = true)) {
                            Icons.Default.LocalBar
                        } else {
                            Icons.Default.ConfirmationNumber
                        },
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = expense.title.ifBlank { "門票" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "門票/過數",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .background(accent.copy(alpha = 0.13f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (expense.note.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = expense.note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = FormatUtils.money(expense.amount, currencySymbol),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = accent
                )
            }

            val receipts = expense.receiptPathList
            if (receipts.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(receipts) { path ->
                        val f = File(path)
                        if (f.exists()) {
                            AsyncImage(
                                model = f,
                                contentDescription = "過數紀錄圖片",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                    .clickable { onPhotoClick(path) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FullscreenPhotoDialog(imagePath: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color.Black)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = File(imagePath),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
            ) {
                Icon(Icons.Default.Close, contentDescription = "關閉", tint = Color.White)
            }
        }
    }
}
