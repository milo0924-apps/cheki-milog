package com.chekilog.app.share

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.chekilog.app.data.OshiColorOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.util.Locale

enum class ShareCardTemplate(val label: String) {
    RANKING("排行清單卡"),
    BAR_RACE("動態跑分表"),
    PHOTO_GRID("拍立得九宮格"),
    REPORT("成果摘要報表")
}

data class ShareRankItem(
    val rank: Int,
    val name: String,
    val groupName: String,
    val count: Int,
    val totalCost: Int,
    val percentage: Float,
    val colorInt: Int,
    val imagePath: String?
)

data class ShareCardConfig(
    val template: ShareCardTemplate = ShareCardTemplate.RANKING,
    val title: String = "Cheki 統計排行",
    val periodLabel: String = "全期間",
    val totalCount: Int = 0,
    val totalCost: Int = 0,
    val activeDays: Int = 0,
    val currencySymbol: String = "NT$",
    val showGroupName: Boolean = true,
    val showCount: Boolean = true,
    val showPercentage: Boolean = true,
    val showCost: Boolean = false,
    val darkBackground: Boolean = false,
    val accentTheme: OshiColorOption = OshiColorOption.PINK,
    val items: List<ShareRankItem> = emptyList(),
    val pageIndex: Int = 0,
    val showAllInOneCard: Boolean = false,
    val maxLongCardItems: Int = 0 // 0 = 全部
)

object ShareCardRenderer {

    private fun toArgb(color: androidx.compose.ui.graphics.Color): Int {
        return Color.argb(
            (color.alpha * 255).toInt(),
            (color.red * 255).toInt(),
            (color.green * 255).toInt(),
            (color.blue * 255).toInt()
        )
    }

    private fun loadSquareBitmap(path: String?, sizePx: Int): Bitmap? {
        if (path.isNullOrBlank()) return null
        val f = File(path)
        if (!f.exists()) return null
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, opts)
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
            var sample = 1
            while (opts.outWidth / sample > sizePx * 2 && opts.outHeight / sample > sizePx * 2) {
                sample *= 2
            }
            val raw = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return null
            val side = minOf(raw.width, raw.height)
            val x = (raw.width - side) / 2
            val y = (raw.height - side) / 2
            val cropped = Bitmap.createBitmap(raw, x, y, side, side)
            if (cropped != raw) raw.recycle()
            val scaled = Bitmap.createScaledBitmap(cropped, sizePx, sizePx, true)
            if (scaled != cropped) cropped.recycle()
            scaled
        }.getOrNull()
    }

    private fun drawCircularAvatar(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        borderColor: Int,
        fallbackInitial: String,
        imagePath: String?
    ) {
        val diameter = (radius * 2).toInt().coerceAtLeast(16)
        val bmp = loadSquareBitmap(imagePath, diameter)
        val save = canvas.save()
        val clipPath = Path().apply { addCircle(cx, cy, radius - 3f, Path.Direction.CW) }
        canvas.clipPath(clipPath)
        if (bmp != null) {
            val dst = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
            canvas.drawBitmap(bmp, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            bmp.recycle()
        } else {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = borderColor }
            canvas.drawCircle(cx, cy, radius, bgPaint)
            val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = radius * 0.85f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            val fm = txtPaint.fontMetrics
            canvas.drawText(fallbackInitial.take(1), cx, cy - (fm.ascent + fm.descent) / 2f, txtPaint)
        }
        canvas.restoreToCount(save)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            color = borderColor
        }
        canvas.drawCircle(cx, cy, radius - 1.5f, borderPaint)
    }

    private fun formatNumber(n: Int): String = NumberFormat.getNumberInstance(Locale.US).format(n)

    fun getEffectiveLongCardItems(config: ShareCardConfig): List<ShareRankItem> {
        return if (config.maxLongCardItems > 0) config.items.take(config.maxLongCardItems) else config.items
    }

    fun getCardHeight(config: ShareCardConfig): Int {
        if (config.template == ShareCardTemplate.RANKING && config.showAllInOneCard) {
            val shown = getEffectiveLongCardItems(config).size
            if (shown > 0) {
                return (322 + shown * 116 + 128).coerceAtLeast(760)
            }
        }
        return 1350
    }

    suspend fun renderBitmap(config: ShareCardConfig): Bitmap = withContext(Dispatchers.Default) {
        val width = 1080
        val height = getCardHeight(config)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val accent = toArgb(config.accentTheme.primaryColor)
        val bgTop = if (config.darkBackground) Color.parseColor("#111218") else blendColor(Color.WHITE, accent, 0.12f)
        val bgBottom = if (config.darkBackground) blendColor(Color.parseColor("#181822"), accent, 0.16f) else Color.parseColor("#FAFAFC")
        val cardBg = if (config.darkBackground) Color.parseColor("#1E202B") else Color.WHITE
        val textPrimary = if (config.darkBackground) Color.parseColor("#F8FAFC") else Color.parseColor("#0F172A")
        val textSecondary = if (config.darkBackground) Color.parseColor("#94A3B8") else Color.parseColor("#64748B")
        val dividerColor = if (config.darkBackground) Color.parseColor("#2E3142") else Color.parseColor("#E2E8F0")

        // Gradient background
        val bgPaint = Paint().apply {
            shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), bgTop, bgBottom, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Subtle decorative circles
        val decoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(if (config.darkBackground) 28 else 26, Color.red(accent), Color.green(accent), Color.blue(accent))
        }
        canvas.drawCircle(width - 80f, 90f, 220f, decoPaint)
        canvas.drawCircle(60f, height - 120f, 180f, decoPaint)

        when (config.template) {
            ShareCardTemplate.RANKING, ShareCardTemplate.BAR_RACE -> drawRankingTemplate(
                canvas, width, height, config, accent, cardBg, textPrimary, textSecondary, dividerColor
            )
            ShareCardTemplate.PHOTO_GRID -> drawPhotoGridTemplate(
                canvas, width, height, config, accent, cardBg, textPrimary, textSecondary
            )
            ShareCardTemplate.REPORT -> drawReportTemplate(
                canvas, width, height, config, accent, cardBg, textPrimary, textSecondary, dividerColor
            )
        }

        // Footer page number only (no watermark)
        val pageCount = getTotalPages(config)
        if (pageCount > 1 && !config.showAllInOneCard) {
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textSecondary
                textSize = 26f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("第 ${config.pageIndex + 1} / $pageCount 頁", width / 2f, height - 36f, footerPaint)
        }
        bmp
    }

    fun getPageSize(template: ShareCardTemplate): Int = when (template) {
        ShareCardTemplate.RANKING, ShareCardTemplate.BAR_RACE -> 8
        ShareCardTemplate.PHOTO_GRID -> 9
        ShareCardTemplate.REPORT -> 4
    }

    fun getTotalPages(config: ShareCardConfig): Int {
        if (config.showAllInOneCard && config.template == ShareCardTemplate.RANKING) return 1
        if (config.template == ShareCardTemplate.REPORT) return 1
        val pageSize = getPageSize(config.template)
        return ((config.items.size + pageSize - 1) / pageSize).coerceAtLeast(1)
    }

    private fun drawRankingTemplate(
        canvas: Canvas,
        width: Int,
        height: Int,
        config: ShareCardConfig,
        accent: Int,
        cardBg: Int,
        textPrimary: Int,
        textSecondary: Int,
        dividerColor: Int
    ) {
        val pad = 56f
        // Header block
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 54f
            typeface = Typeface.DEFAULT_BOLD
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 32f
            typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText(config.periodLabel, pad, 96f, subPaint)
        canvas.drawText(config.title, pad, 162f, titlePaint)

        // Summary pill bar (always includes 張數 / 天數 / 總人數, plus 花費 if showCost)
        val pillRect = RectF(pad, 192f, width - pad, 290f)
        canvas.drawRoundRect(pillRect, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg })
        val cols = if (config.showCost) 4 else 3
        val statValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = if (cols == 4) 34f else 40f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val statLblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 22f
            textAlign = Paint.Align.CENTER
        }

        val colWidth = pillRect.width() / cols
        canvas.drawText("${formatNumber(config.totalCount)} 張", pillRect.left + colWidth * 0.5f, 240f, statValPaint)
        canvas.drawText("總拍攝張數", pillRect.left + colWidth * 0.5f, 272f, statLblPaint)

        canvas.drawText("${config.activeDays} 天", pillRect.left + colWidth * 1.5f, 240f, statValPaint)
        canvas.drawText("參戰天數", pillRect.left + colWidth * 1.5f, 272f, statLblPaint)

        canvas.drawText("${formatNumber(config.items.size)} 人", pillRect.left + colWidth * 2.5f, 240f, statValPaint)
        canvas.drawText("總人數", pillRect.left + colWidth * 2.5f, 272f, statLblPaint)

        if (config.showCost) {
            canvas.drawText("${config.currencySymbol}${formatNumber(config.totalCost)}", pillRect.left + colWidth * 3.5f, 240f, statValPaint)
            canvas.drawText("累積花費", pillRect.left + colWidth * 3.5f, 272f, statLblPaint)
        }

        // Ranking Card Container
        val listTop = 322f
        val listBottom = height - 88f
        val containerRect = RectF(pad, listTop, width - pad, listBottom)
        canvas.drawRoundRect(containerRect, 32f, 32f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg })

        val topItems = if (config.showAllInOneCard) {
            getEffectiveLongCardItems(config)
        } else {
            val start = config.pageIndex * 8
            config.items.drop(start).take(8)
        }
        if (topItems.isEmpty()) return
        val maxCount = config.items.maxOf { it.count }.coerceAtLeast(1)
        val slotCount = if (config.showAllInOneCard) topItems.size.coerceAtLeast(1) else 8
        val rowHeight = (containerRect.height() - 40f) / slotCount.toFloat()

        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 33f
            typeface = Typeface.DEFAULT_BOLD
        }
        val groupPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 23f
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 32f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.RIGHT
        }
        val pctPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 22f
            textAlign = Paint.Align.RIGHT
        }
        val rankPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 34f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val barBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dividerColor }

        topItems.forEachIndexed { idx, item ->
            val rowTop = listTop + 20f + idx * rowHeight
            val cy = rowTop + rowHeight / 2f

            // Rank
            rankPaint.color = when (item.rank) {
                1 -> Color.parseColor("#EAB308")
                2 -> Color.parseColor("#94A3B8")
                3 -> Color.parseColor("#D97706")
                else -> textSecondary
            }
            canvas.drawText("${item.rank}", containerRect.left + 44f, cy + 12f, rankPaint)

            // Avatar
            val avatarRadius = 38f
            val avatarCx = containerRect.left + 120f
            drawCircularAvatar(canvas, avatarCx, cy, avatarRadius, item.colorInt, item.name, item.imagePath)

            // Name & Group
            val textX = avatarCx + avatarRadius + 24f
            val rightX = containerRect.right - 34f
            val displayTitle = if (config.showGroupName && item.groupName.isNotBlank()) {
                "${item.name}"
            } else item.name
            canvas.drawText(truncate(displayTitle, 14), textX, cy - 10f, namePaint)
            if (config.showGroupName && item.groupName.isNotBlank()) {
                val nameWidth = namePaint.measureText(truncate(displayTitle, 14))
                canvas.drawText(truncate(item.groupName, 14), textX + nameWidth + 14f, cy - 10f, groupPaint)
            }

            // Progress Bar
            val barLeft = textX
            val barRight = rightX - 180f
            val barTop = cy + 12f
            val barBottom = barTop + 14f
            canvas.drawRoundRect(RectF(barLeft, barTop, barRight, barBottom), 7f, 7f, barBgPaint)
            val ratio = (item.count.toFloat() / maxCount.toFloat()).coerceIn(0.05f, 1f)
            val fillRight = barLeft + (barRight - barLeft) * ratio
            canvas.drawRoundRect(
                RectF(barLeft, barTop, fillRight, barBottom),
                7f, 7f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = item.colorInt }
            )

            // Right Count / Cost / Pct
            val primaryRight = when {
                config.showCount -> "${formatNumber(item.count)} 張"
                config.showCost -> "${config.currencySymbol}${formatNumber(item.totalCost)}"
                else -> ""
            }
            if (primaryRight.isNotEmpty()) {
                canvas.drawText(primaryRight, rightX, cy - 4f, valuePaint)
            }
            val subRight = buildString {
                if (config.showPercentage) append(String.format(Locale.US, "%.1f%%", item.percentage))
                if (config.showCost && config.showCount && item.totalCost > 0) {
                    if (isNotEmpty()) append(" · ")
                    append("${config.currencySymbol}${formatNumber(item.totalCost)}")
                }
            }
            if (subRight.isNotEmpty()) {
                canvas.drawText(subRight, rightX, cy + 28f, pctPaint)
            }
        }
    }

    private fun drawPhotoGridTemplate(
        canvas: Canvas,
        width: Int,
        height: Int,
        config: ShareCardConfig,
        accent: Int,
        cardBg: Int,
        textPrimary: Int,
        textSecondary: Int
    ) {
        val pad = 48f
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 30f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 48f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 26f
            textAlign = Paint.Align.CENTER
        }

        canvas.drawText(config.periodLabel, width / 2f, 84f, subPaint)
        canvas.drawText(config.title, width / 2f, 144f, titlePaint)
        val metaText = buildString {
            append("共 ${formatNumber(config.totalCount)} 張 · ${config.activeDays} 天參戰 · ${formatNumber(config.items.size)} 人")
            if (config.showCost && config.totalCost > 0) {
                append(" · ${config.currencySymbol}${formatNumber(config.totalCost)}")
            }
        }
        canvas.drawText(metaText, width / 2f, 188f, metaPaint)

        val gridTop = 212f
        val gap = 18f
        val cellW = (width - pad * 2 - gap * 2) / 3f
        val cellH = (height - 80f - gridTop - gap * 2) / 3f
        val topItems = config.items.drop(config.pageIndex * 9).take(9)

        val polaroidBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cardBg
            setShadowLayer(12f, 0f, 6f, Color.argb(30, 0, 0, 0))
        }
        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 25f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val countPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 21f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }

        topItems.forEachIndexed { idx, item ->
            val col = idx % 3
            val row = idx / 3
            val left = pad + col * (cellW + gap)
            val top = gridTop + row * (cellH + gap)
            val rect = RectF(left, top, left + cellW, top + cellH)
            canvas.drawRoundRect(rect, 20f, 20f, polaroidBg)

            // Photo area inside polaroid (leave 82px chin at bottom for name + Cheki count)
            val topPad = 12f
            val chinHeight = 76f
            val photoSize = minOf(cellW - 28f, cellH - topPad - chinHeight)
            val photoLeft = left + (cellW - photoSize) / 2f
            val photoRect = RectF(photoLeft, top + topPad, photoLeft + photoSize, top + topPad + photoSize)
            val bmp = loadSquareBitmap(item.imagePath, photoSize.toInt())
            val save = canvas.save()
            val clip = Path().apply { addRoundRect(photoRect, 12f, 12f, Path.Direction.CW) }
            canvas.clipPath(clip)
            if (bmp != null) {
                canvas.drawBitmap(bmp, null, photoRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                bmp.recycle()
            } else {
                canvas.drawRect(photoRect, Paint().apply { color = item.colorInt })
                val initPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 84f
                    typeface = Typeface.DEFAULT_BOLD
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText(item.name.take(1), photoRect.centerX(), photoRect.centerY() + 28f, initPaint)
            }
            canvas.restoreToCount(save)

            // Colored border around photo
            canvas.drawRoundRect(
                photoRect, 12f, 12f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 4f
                    color = item.colorInt
                }
            )

            // Rank pill in top-left of photo
            val badgeRect = RectF(photoRect.left + 10f, photoRect.top + 10f, photoRect.left + 64f, photoRect.top + 48f)
            canvas.drawRoundRect(badgeRect, 14f, 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = item.colorInt })
            val badgeTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 23f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("#${item.rank}", badgeRect.centerX(), badgeRect.centerY() + 8f, badgeTxt)

            // Chin text (fits cleanly inside rect.bottom without overlapping next row)
            canvas.drawText(truncate(item.name, 10), rect.centerX(), photoRect.bottom + 32f, namePaint)
            val bottomInfo = buildString {
                if (config.showCount) append("${formatNumber(item.count)} 張")
                if (config.showPercentage) {
                    if (isNotEmpty()) append(" · ")
                    append(String.format(Locale.US, "%.0f%%", item.percentage))
                }
            }
            canvas.drawText(bottomInfo, rect.centerX(), photoRect.bottom + 62f, countPaint)
        }
    }

    private fun drawReportTemplate(
        canvas: Canvas,
        width: Int,
        height: Int,
        config: ShareCardConfig,
        accent: Int,
        cardBg: Int,
        textPrimary: Int,
        textSecondary: Int,
        dividerColor: Int
    ) {
        val pad = 56f
        // Top hero banner
        val heroRect = RectF(pad, 64f, width - pad, 500f)
        canvas.drawRoundRect(heroRect, 36f, 36f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg })

        val topMember = config.items.firstOrNull()
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 30f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("${config.periodLabel} · ${config.title}", width / 2f, 122f, labelPaint)

        if (topMember != null) {
            drawCircularAvatar(canvas, width / 2f, 250f, 92f, topMember.colorInt, topMember.name, topMember.imagePath)
            val mvpPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textPrimary
                textSize = 44f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            val mvpSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textSecondary
                textSize = 28f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("No.1 ${topMember.name}", width / 2f, 404f, mvpPaint)
            val subStr = buildString {
                if (config.showGroupName && topMember.groupName.isNotBlank()) append("${topMember.groupName} · ")
                append("${formatNumber(topMember.count)} 張 (${String.format(Locale.US, "%.1f%%", topMember.percentage)})")
            }
            canvas.drawText(subStr, width / 2f, 452f, mvpSub)
        }

        // 2x2 Stat grid
        val tileGap = 24f
        val tileW = (width - pad * 2 - tileGap) / 2f
        val tileH = 170f
        val tileTop = 532f

        val tiles = listOf(
            Pair("總拍攝張數", "${formatNumber(config.totalCount)} 張"),
            Pair("出勤參戰天數", "${config.activeDays} 天"),
            Pair("總人數", "${formatNumber(config.items.size)} 人"),
            if (config.showCost) {
                Pair("總花費金額", "${config.currencySymbol}${formatNumber(config.totalCost)}")
            } else {
                Pair(
                    "平均單日張數",
                    if (config.activeDays > 0) String.format(Locale.US, "%.1f 張", config.totalCount.toFloat() / config.activeDays) else "—"
                )
            }
        )

        val tileLbl = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 26f
        }
        val tileVal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 48f
            typeface = Typeface.DEFAULT_BOLD
        }
        tiles.forEachIndexed { i, (k, v) ->
            val col = i % 2
            val row = i / 2
            val l = pad + col * (tileW + tileGap)
            val t = tileTop + row * (tileH + tileGap)
            canvas.drawRoundRect(RectF(l, t, l + tileW, t + tileH), 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg })
            canvas.drawText(k, l + 34f, t + 58f, tileLbl)
            canvas.drawText(v, l + 34f, t + 126f, tileVal)
        }

        // Top 4 mini bars
        val miniTop = tileTop + tileH * 2 + tileGap + 30f
        val miniRect = RectF(pad, miniTop, width - pad, height - 88f)
        canvas.drawRoundRect(miniRect, 32f, 32f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg })
        val items = config.items.take(4)
        if (items.isNotEmpty()) {
            val maxC = items.maxOf { it.count }.coerceAtLeast(1)
            val rowH = (miniRect.height() - 32f) / 4f
            val nPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textPrimary
                textSize = 30f
                typeface = Typeface.DEFAULT_BOLD
            }
            val cPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textSecondary
                textSize = 28f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.RIGHT
            }
            items.forEachIndexed { idx, item ->
                val cy = miniTop + 16f + idx * rowH + rowH / 2f
                drawCircularAvatar(canvas, miniRect.left + 58f, cy, 28f, item.colorInt, item.name, item.imagePath)
                canvas.drawText("#${item.rank} ${truncate(item.name, 12)}", miniRect.left + 106f, cy - 6f, nPaint)
                canvas.drawText("${formatNumber(item.count)} 張", miniRect.right - 34f, cy - 6f, cPaint)
                val barL = miniRect.left + 106f
                val barR = miniRect.right - 34f
                canvas.drawRoundRect(RectF(barL, cy + 12f, barR, cy + 24f), 6f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dividerColor })
                val fill = barL + (barR - barL) * (item.count.toFloat() / maxC.toFloat()).coerceIn(0.05f, 1f)
                canvas.drawRoundRect(RectF(barL, cy + 12f, fill, cy + 24f), 6f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = item.colorInt })
            }
        }
    }

    private fun blendColor(base: Int, tint: Int, ratio: Float): Int {
        val inv = 1f - ratio
        val r = (Color.red(base) * inv + Color.red(tint) * ratio).toInt().coerceIn(0, 255)
        val g = (Color.green(base) * inv + Color.green(tint) * ratio).toInt().coerceIn(0, 255)
        val b = (Color.blue(base) * inv + Color.blue(tint) * ratio).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun truncate(s: String, maxLen: Int): String {
        return if (s.length <= maxLen) s else s.take(maxLen - 1) + "…"
    }

    suspend fun saveBitmapToGallery(context: Context, bitmap: Bitmap, filenamePrefix: String = "ChekiLog"): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val name = "${filenamePrefix}_${System.currentTimeMillis()}.png"
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/ChekiLog")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching false
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                } ?: return@runCatching false
                true
            }.getOrDefault(false)
        }

    suspend fun shareBitmaps(context: Context, bitmaps: List<Bitmap>, chooserTitle: String = "分享 ChekiLog 成果圖卡") {
        if (bitmaps.size <= 1) {
            bitmaps.firstOrNull()?.let { shareBitmap(context, it, chooserTitle) }
            return
        }
        val uris = ArrayList<android.net.Uri>()
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "share_cards").apply { mkdirs() }
            val ts = System.currentTimeMillis()
            bitmaps.forEachIndexed { idx, bmp ->
                val f = File(dir, "chekilog_card_${ts}_p${idx + 1}.png")
                FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                uris.add(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f))
            }
        }
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/png"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (uris.isNotEmpty()) {
                val clip = android.content.ClipData.newRawUri("", uris[0])
                for (i in 1 until uris.size) clip.addItem(android.content.ClipData.Item(uris[i]))
                clipData = clip
            }
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    }

    suspend fun shareBitmap(context: Context, bitmap: Bitmap, chooserTitle: String = "分享成果圖卡") {
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "share_cards").apply { mkdirs() }
            val f = File(dir, "chekilog_card_${System.currentTimeMillis()}.png")
            FileOutputStream(f).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            f
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = android.content.ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    }

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = android.content.ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    }
}
