package com.chekilog.app.share

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.chekilog.app.data.ChekiRecordEntity
import com.chekilog.app.data.OshiColorOption
import com.chekilog.app.ui.ChekiUiState
import com.chekilog.app.ui.components.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

data class RaceMemberInfo(
    val key: String,
    val name: String,
    val colorInt: Int,
    val imagePath: String?
)

data class RaceKeyframe(
    val label: String,
    val countsByKey: Map<String, Int>,
    val rankIndexByKey: Map<String, Int>,
    val maxCount: Int,
    val totalChekis: Int,
    val activeDays: Int,
    val memberCount: Int
)

data class BarChartRaceData(
    val dateRangeLabel: String,
    val members: Map<String, RaceMemberInfo>,
    val keyframes: List<RaceKeyframe>
)

object BarChartRaceRenderer {

    const val VIDEO_WIDTH = 720
    const val VIDEO_HEIGHT = 896 // Divisible by 16 for 100% H.264 encoder compatibility, ~4:5 ratio
    private const val VIDEO_FPS = 30

    private fun toArgb(color: androidx.compose.ui.graphics.Color): Int {
        return Color.argb(
            (color.alpha * 255).toInt(),
            (color.red * 255).toInt(),
            (color.green * 255).toInt(),
            (color.blue * 255).toInt()
        )
    }

    private fun formatNumber(n: Int): String = NumberFormat.getNumberInstance(Locale.US).format(n)

    fun buildRaceData(
        records: List<ChekiRecordEntity>,
        state: ChekiUiState,
        mergeSamePerson: Boolean,
        isMonthMode: Boolean
    ): BarChartRaceData {
        val visibleRecs = records
            .filter { r ->
                r.count > 0 && r.dateEpochDay > 0L && state.memberMap[r.memberId]?.isHidden == false
            }
            .sortedBy { it.dateEpochDay }

        if (visibleRecs.isEmpty()) {
            return BarChartRaceData("", emptyMap(), emptyList())
        }

        val members = mutableMapOf<String, RaceMemberInfo>()
        fun keyOf(rec: ChekiRecordEntity): String {
            val m = state.memberMap[rec.memberId]
            return if (mergeSamePerson && m?.samePersonId != null) "sp_${m.samePersonId}" else "m_${rec.memberId}"
        }

        for (rec in visibleRecs) {
            val k = keyOf(rec)
            if (k !in members) {
                val rep = if (k.startsWith("sp_")) {
                    val sid = k.removePrefix("sp_").toInt()
                    state.members.filter { it.samePersonId == sid && !it.isHidden }
                        .minByOrNull { it.samePersonOrder }
                        ?: state.memberMap[rec.memberId]
                } else {
                    state.memberMap[rec.memberId]
                }
                members[k] = RaceMemberInfo(
                    key = k,
                    name = rep?.name ?: "未知成員",
                    colorInt = FormatUtils.memberColorInt(rep),
                    imagePath = rep?.imagePath
                )
            }
        }

        val minDate = LocalDate.ofEpochDay(visibleRecs.first().dateEpochDay)
        val maxDate = LocalDate.ofEpochDay(visibleRecs.last().dateEpochDay)
        val dateRangeLabel = "${minDate.year}/${minDate.monthValue}/${minDate.dayOfMonth} – ${maxDate.year}/${maxDate.monthValue}/${maxDate.dayOfMonth}"

        val keyframes = mutableListOf<RaceKeyframe>()
        val runningCounts = mutableMapOf<String, Int>()
        val seenDays = mutableSetOf<Long>()
        var recIdx = 0

        if (isMonthMode) {
            // Daily keyframes on each active day in the month
            val uniqueDays = visibleRecs.map { it.dateEpochDay }.distinct().sorted()
            for (day in uniqueDays) {
                while (recIdx < visibleRecs.size && visibleRecs[recIdx].dateEpochDay <= day) {
                    val r = visibleRecs[recIdx++]
                    val k = keyOf(r)
                    runningCounts[k] = (runningCounts[k] ?: 0) + r.count
                    seenDays.add(r.dateEpochDay)
                }
                val d = LocalDate.ofEpochDay(day)
                keyframes.add(buildKeyframe("${d.monthValue}月${d.dayOfMonth}日", runningCounts, seenDays.size))
            }
        } else {
            // Monthly keyframes from first month to last month
            var ym = YearMonth.of(minDate.year, minDate.monthValue)
            val endYm = YearMonth.of(maxDate.year, maxDate.monthValue)
            while (!ym.isAfter(endYm)) {
                val endDay = ym.atEndOfMonth().toEpochDay()
                while (recIdx < visibleRecs.size && visibleRecs[recIdx].dateEpochDay <= endDay) {
                    val r = visibleRecs[recIdx++]
                    val k = keyOf(r)
                    runningCounts[k] = (runningCounts[k] ?: 0) + r.count
                    seenDays.add(r.dateEpochDay)
                }
                keyframes.add(buildKeyframe("${ym.year}年${ym.monthValue}月", runningCounts, seenDays.size))
                ym = ym.plusMonths(1)
            }
        }

        // Always prepend a 0-count starting keyframe so the race smoothly grows from 0
        if (keyframes.isNotEmpty()) {
            val first = keyframes.first()
            val zeroStart = RaceKeyframe(
                label = first.label,
                countsByKey = first.countsByKey.mapValues { 0 },
                rankIndexByKey = first.rankIndexByKey,
                maxCount = first.maxCount.coerceAtLeast(1),
                totalChekis = 0,
                activeDays = 0,
                memberCount = 0
            )
            keyframes.add(0, zeroStart)
        }

        return BarChartRaceData(
            dateRangeLabel = dateRangeLabel,
            members = members,
            keyframes = keyframes
        )
    }

    private fun buildKeyframe(
        label: String,
        runningCounts: Map<String, Int>,
        activeDays: Int
    ): RaceKeyframe {
        val snapshot = HashMap(runningCounts)
        val sortedKeys = snapshot.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }
        val rankIdx = mutableMapOf<String, Int>()
        sortedKeys.forEachIndexed { idx, k -> rankIdx[k] = idx }
        val maxVal = snapshot.values.maxOrNull()?.coerceAtLeast(1) ?: 1
        val total = snapshot.values.sum()
        return RaceKeyframe(
            label = label,
            countsByKey = snapshot,
            rankIndexByKey = rankIdx,
            maxCount = maxVal,
            totalChekis = total,
            activeDays = activeDays,
            memberCount = snapshot.count { it.value > 0 }
        )
    }

    fun loadAvatarCache(members: Map<String, RaceMemberInfo>, sizePx: Int = 72): Map<String, Bitmap> {
        val cache = mutableMapOf<String, Bitmap>()
        for ((k, m) in members) {
            val path = m.imagePath ?: continue
            val f = File(path)
            if (!f.exists()) continue
            runCatching {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, opts)
                if (opts.outWidth <= 0 || opts.outHeight <= 0) return@runCatching
                var sample = 1
                while (opts.outWidth / sample > sizePx * 2 && opts.outHeight / sample > sizePx * 2) {
                    sample *= 2
                }
                val raw = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
                    ?: return@runCatching
                val side = minOf(raw.width, raw.height)
                val cropped = Bitmap.createBitmap(raw, (raw.width - side) / 2, (raw.height - side) / 2, side, side)
                if (cropped != raw) raw.recycle()
                val scaled = Bitmap.createScaledBitmap(cropped, sizePx, sizePx, true)
                if (scaled != cropped) cropped.recycle()

                // Pre-clip to circle for ultra-fast frame rendering
                val circle = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                val c = Canvas(circle)
                val clip = Path().apply { addCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f, Path.Direction.CW) }
                c.clipPath(clip)
                c.drawBitmap(scaled, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                scaled.recycle()
                cache[k] = circle
            }
        }
        return cache
    }

    fun recycleAvatarCache(cache: Map<String, Bitmap>) {
        cache.values.forEach { if (!it.isRecycled) it.recycle() }
    }

    private fun smoothstep(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun isLightColor(colorInt: Int): Boolean {
        val r = Color.red(colorInt)
        val g = Color.green(colorInt)
        val b = Color.blue(colorInt)
        val luminance = (0.299 * r + 0.587 * g + 0.114 * b)
        return luminance > 165.0
    }

    private fun truncate(s: String, maxLen: Int): String =
        if (s.length <= maxLen) s else s.take(maxLen - 1) + "…"

    /**
     * Draws a single frame of the animated Bar Chart Race at normalized progress [0f..1f].
     * The last ~15% of progress holds the final frame cleanly for reading.
     */
    fun drawFrame(
        canvas: Canvas,
        width: Int,
        height: Int,
        data: BarChartRaceData,
        avatars: Map<String, Bitmap>,
        progress: Float,
        topN: Int,
        darkBackground: Boolean,
        accentTheme: OshiColorOption
    ) {
        val w = width.toFloat()
        val h = height.toFloat()
        val scale = w / 720f

        val accent = toArgb(accentTheme.primaryColor)
        val bgColor = if (darkBackground) Color.parseColor("#13151E") else Color.parseColor("#FAFAFB")
        val trackColor = if (darkBackground) Color.parseColor("#252938") else Color.parseColor("#E5E7EB")
        val textPrimary = if (darkBackground) Color.parseColor("#F8FAFC") else Color.parseColor("#111827")
        val textSecondary = if (darkBackground) Color.parseColor("#94A3B8") else Color.parseColor("#6B7280")
        val borderStroke = if (darkBackground) Color.parseColor("#2F3448") else Color.parseColor("#D1D5DB")

        // Background
        canvas.drawColor(bgColor)

        if (data.keyframes.isEmpty()) {
            val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textSecondary
                textSize = 28f * scale
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("此期間尚無紀錄", w / 2f, h / 2f, emptyPaint)
            return
        }

        // Map progress [0..0.85] -> keyframes [0..last], [0.85..1.0] -> hold final frame
        val animFrac = (progress / 0.85f).coerceIn(0f, 1f)
        val maxIdx = (data.keyframes.size - 1).coerceAtLeast(1)
        val exactPos = animFrac * maxIdx
        val idx0 = exactPos.toInt().coerceIn(0, data.keyframes.lastIndex)
        val idx1 = (idx0 + 1).coerceIn(0, data.keyframes.lastIndex)
        val localT = smoothstep(exactPos - idx0)

        val kf0 = data.keyframes[idx0]
        val kf1 = data.keyframes[idx1]

        val pad = 34f * scale

        // Top small title
        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 20f * scale
            typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText("動態跑分表", pad, 46f * scale, tagPaint)

        // Huge animated period label (e.g., 2026年12月)
        val displayLabel = if (localT < 0.5f) kf0.label else kf1.label
        val heroColor = if (accentTheme == OshiColorOption.WHITE) {
            if (darkBackground) Color.WHITE else Color.parseColor("#18181B")
        } else accent
        val periodPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = heroColor
            textSize = 62f * scale
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(displayLabel, pad, 114f * scale, periodPaint)

        // Date range + running totals
        val interpTotal = lerp(kf0.totalChekis.toFloat(), kf1.totalChekis.toFloat(), localT).roundToInt()
        val interpDays = lerp(kf0.activeDays.toFloat(), kf1.activeDays.toFloat(), localT).roundToInt()
        val interpMembers = lerp(kf0.memberCount.toFloat(), kf1.memberCount.toFloat(), localT).roundToInt()
        val rangePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 20f * scale
        }
        canvas.drawText(
            "${data.dateRangeLabel}  ·  ${formatNumber(interpTotal)} 張 · $interpDays 天 · $interpMembers 人",
            pad,
            150f * scale,
            rangePaint
        )

        // Compute interpolated bars
        val allKeys = (kf0.countsByKey.keys + kf1.countsByKey.keys).toSet()
        val interpMax = max(1f, lerp(kf0.maxCount.toFloat(), kf1.maxCount.toFloat(), localT))

        data class BarEntry(
            val key: String,
            val info: RaceMemberInfo,
            val value: Float,
            val displayInt: Int,
            val ySlot: Float
        )

        val entries = allKeys.mapNotNull { k ->
            val info = data.members[k] ?: return@mapNotNull null
            val v0 = (kf0.countsByKey[k] ?: 0).toFloat()
            val v1 = (kf1.countsByKey[k] ?: 0).toFloat()
            val v = lerp(v0, v1, localT)
            if (v <= 0.05f && v1 <= 0f) return@mapNotNull null
            val r0 = (kf0.rankIndexByKey[k] ?: (topN + 1)).coerceAtMost(topN + 1).toFloat()
            val r1 = (kf1.rankIndexByKey[k] ?: (topN + 1)).coerceAtMost(topN + 1).toFloat()
            val ySlot = lerp(r0, r1, localT)
            if (ySlot > topN + 0.25f) return@mapNotNull null
            BarEntry(k, info, v, v.roundToInt().coerceAtLeast(0), ySlot)
        }.sortedBy { it.ySlot }

        // Compute tied display ranks (1, 1, 3, ...)
        val sortedByVal = entries.sortedByDescending { it.displayInt }
        val rankNumberMap = mutableMapOf<String, Int>()
        var currentRank = 1
        sortedByVal.forEachIndexed { i, e ->
            if (i > 0 && e.displayInt < sortedByVal[i - 1].displayInt) {
                currentRank = i + 1
            }
            rankNumberMap[e.key] = currentRank
        }

        // Layout geometry for topN rows
        val chartTop = 178f * scale
        val chartBottom = h - 76f * scale
        val rowPitch = (chartBottom - chartTop) / topN.toFloat()
        val barHeight = (rowPitch * 0.74f).coerceIn(28f * scale, 48f * scale)
        val avatarRadius = barHeight * 0.48f

        val rankX = pad + 18f * scale
        val barLeft = pad + 42f * scale
        val countReserve = 76f * scale
        val barRight = w - pad - countReserve
        val barTrackWidth = (barRight - barLeft).coerceAtLeast(120f * scale)

        val rankPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = (barHeight * 0.56f).coerceIn(18f * scale, 26f * scale)
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = trackColor }
        val barBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * scale
            color = borderStroke
        }
        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = (barHeight * 0.56f).coerceIn(18f * scale, 25f * scale)
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.LEFT
        }
        val countPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = (barHeight * 0.62f).coerceIn(20f * scale, 28f * scale)
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.LEFT
        }
        val avatarRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f * scale
        }

        // Clip chart area so entering/exiting bars slide smoothly in/out
        val chartSave = canvas.save()
        canvas.clipRect(0f, chartTop - 4f * scale, w, chartBottom + 4f * scale)

        // Draw static background tracks for topN slots
        for (slot in 0 until topN) {
            val cy = chartTop + slot * rowPitch + rowPitch / 2f
            val top = cy - barHeight / 2f
            val bottom = cy + barHeight / 2f
            canvas.drawRoundRect(
                RectF(barLeft, top, barRight, bottom),
                barHeight / 2f,
                barHeight / 2f,
                trackPaint
            )
        }

        // Draw racing bars
        for (entry in entries) {
            val cy = chartTop + entry.ySlot * rowPitch + rowPitch / 2f
            val top = cy - barHeight / 2f
            val bottom = cy + barHeight / 2f
            val alpha = if (entry.ySlot > topN - 1) {
                ((topN - entry.ySlot).coerceIn(0f, 1f) * 255).toInt()
            } else 255
            if (alpha <= 5) continue

            val ratio = (entry.value / interpMax).coerceIn(0f, 1f)
            val minBarW = barHeight * 1.15f
            val fillRight = barLeft + max(minBarW, barTrackWidth * ratio)

            // Rank number
            rankPaint.alpha = alpha
            val fmRank = rankPaint.fontMetrics
            val rankStr = "${rankNumberMap[entry.key] ?: ""}"
            canvas.drawText(rankStr, rankX, cy - (fmRank.ascent + fmRank.descent) / 2f, rankPaint)

            // Filled Oshi-colored bar
            val barFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = entry.info.colorInt
                this.alpha = alpha
            }
            val barRect = RectF(barLeft, top, fillRight, bottom)
            canvas.drawRoundRect(barRect, barHeight / 2f, barHeight / 2f, barFillPaint)
            if (isLightColor(entry.info.colorInt)) {
                barBorderPaint.alpha = alpha
                canvas.drawRoundRect(barRect, barHeight / 2f, barHeight / 2f, barBorderPaint)
            }

            // Circular avatar anchored at barLeft
            val avatarCx = barLeft + avatarRadius + 2f * scale
            val avBmp = avatars[entry.key]
            if (avBmp != null && !avBmp.isRecycled) {
                val dst = RectF(
                    avatarCx - avatarRadius + 1f,
                    cy - avatarRadius + 1f,
                    avatarCx + avatarRadius - 1f,
                    cy + avatarRadius - 1f
                )
                val avPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.alpha = alpha }
                canvas.drawBitmap(avBmp, null, dst, avPaint)
            } else {
                val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = entry.info.colorInt
                    this.alpha = alpha
                }
                canvas.drawCircle(avatarCx, cy, avatarRadius - 1f, fallbackPaint)
            }
            avatarRingPaint.color = if (darkBackground) Color.parseColor("#13151E") else Color.WHITE
            avatarRingPaint.alpha = alpha
            canvas.drawCircle(avatarCx, cy, avatarRadius - 1f, avatarRingPaint)

            // Member name inside bar (with smart contrast)
            val nameX = barLeft + avatarRadius * 2f + 12f * scale
            val nameStr = truncate(entry.info.name, 14)
            val nameWidth = namePaint.measureText(nameStr)
            val fitsInsideBar = (nameX + nameWidth + 10f * scale) <= fillRight
            namePaint.color = when {
                fitsInsideBar -> if (isLightColor(entry.info.colorInt)) Color.parseColor("#111827") else Color.WHITE
                else -> textPrimary
            }
            namePaint.alpha = alpha
            val fmName = namePaint.fontMetrics
            canvas.drawText(nameStr, nameX, cy - (fmName.ascent + fmName.descent) / 2f, namePaint)

            // Count value right next to bar tip (keep clear of name if name extends outside bar!)
            val countX = max(fillRight + 10f * scale, if (!fitsInsideBar) nameX + nameWidth + 12f * scale else fillRight + 10f * scale)
                .coerceAtMost(w - pad - 48f * scale)
            countPaint.alpha = alpha
            val fmCnt = countPaint.fontMetrics
            canvas.drawText(formatNumber(entry.displayInt), countX, cy - (fmCnt.ascent + fmCnt.descent) / 2f, countPaint)
        }

        canvas.restoreToCount(chartSave)

        // Footer (left: 顯示前 N 項, no watermark)
        val footerLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 20f * scale
            textAlign = Paint.Align.LEFT
        }
        canvas.drawText("顯示前 $topN 項", pad, h - 26f * scale, footerLeftPaint)
    }

    /**
     * Renders a single preview Bitmap (used when scrubbing or static snapshot).
     */
    suspend fun renderPreviewBitmap(
        data: BarChartRaceData,
        avatars: Map<String, Bitmap>,
        progress: Float,
        topN: Int,
        darkBackground: Boolean,
        accentTheme: OshiColorOption
    ): Bitmap = withContext(Dispatchers.Default) {
        val bmp = Bitmap.createBitmap(VIDEO_WIDTH, VIDEO_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawFrame(canvas, VIDEO_WIDTH, VIDEO_HEIGHT, data, avatars, progress, topN, darkBackground, accentTheme)
        bmp
    }

    private fun fillYuv420ImageFromArgb(
        image: android.media.Image,
        pixels: IntArray,
        width: Int,
        height: Int
    ) {
        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        for (y in 0 until height) {
            val rowOffset = y * width
            val yOutRow = y * yRowStride
            val isEvenRow = (y and 1) == 0
            val uvRow = y shr 1
            val uOutRow = uvRow * uRowStride
            val vOutRow = uvRow * vRowStride

            for (x in 0 until width) {
                val argb = pixels[rowOffset + x]
                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF

                val yVal = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)
                yBuf.put(yOutRow + x * yPixelStride, yVal.toByte())

                if (isEvenRow && (x and 1) == 0) {
                    val uvCol = x shr 1
                    val uVal = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val vVal = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    uBuf.put(uOutRow + uvCol * uPixelStride, uVal.toByte())
                    vBuf.put(vOutRow + uvCol * vPixelStride, vVal.toByte())
                }
            }
        }
    }

    /**
     * Encodes the animated Bar Chart Race directly into a standard H.264 MP4 video
     * using Android's native MediaCodec (COLOR_FormatYUV420Flexible ByteBuffer input) + MediaMuxer.
     * ByteBuffer input guarantees exact presentation timestamps with ZERO dropped frames on all devices.
     */
    suspend fun exportMp4(
        context: Context,
        data: BarChartRaceData,
        topN: Int,
        darkBackground: Boolean,
        accentTheme: OshiColorOption,
        durationSeconds: Float = 10f,
        onProgress: (Float) -> Unit = {}
    ): File = withContext(Dispatchers.Default) {
        val outDir = File(context.cacheDir, "share_videos").apply { mkdirs() }
        val outFile = File(outDir, "Chekmilog_race_${System.currentTimeMillis()}.mp4")
        val avatars = loadAvatarCache(data.members, sizePx = 72)

        val totalFrames = (durationSeconds * VIDEO_FPS).roundToInt().coerceAtLeast(VIDEO_FPS * 3)
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, VIDEO_WIDTH, VIDEO_HEIGHT).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 3_500_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, VIDEO_FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false
        var trackIndex = -1
        var muxedFrameCount = 0L

        val frameBitmap = Bitmap.createBitmap(VIDEO_WIDTH, VIDEO_HEIGHT, Bitmap.Config.ARGB_8888)
        val frameCanvas = Canvas(frameBitmap)
        val pixels = IntArray(VIDEO_WIDTH * VIDEO_HEIGHT)

        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()

            fun drainEncoder(waitForEos: Boolean) {
                while (true) {
                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, if (waitForEos) 10_000L else 0L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!waitForEos) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                trackIndex = muxer.addTrack(codec.outputFormat)
                                muxer.start()
                                muxerStarted = true
                            }
                        }
                        outIdx >= 0 -> {
                            val encodedData = codec.getOutputBuffer(outIdx)
                            if (encodedData != null) {
                                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                    bufferInfo.size = 0
                                }
                                if (bufferInfo.size > 0 && muxerStarted) {
                                    encodedData.position(bufferInfo.offset)
                                    encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                    bufferInfo.presentationTimeUs = (muxedFrameCount * 1_000_000L) / VIDEO_FPS
                                    muxedFrameCount++
                                    muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                break
                            }
                        }
                    }
                }
            }

            for (frameIdx in 0 until totalFrames) {
                val p = frameIdx.toFloat() / (totalFrames - 1).coerceAtLeast(1).toFloat()
                drawFrame(frameCanvas, VIDEO_WIDTH, VIDEO_HEIGHT, data, avatars, p, topN, darkBackground, accentTheme)
                frameBitmap.getPixels(pixels, 0, VIDEO_WIDTH, 0, 0, VIDEO_WIDTH, VIDEO_HEIGHT)

                var queued = false
                while (!queued) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inputImage = codec.getInputImage(inIdx)
                        if (inputImage != null) {
                            fillYuv420ImageFromArgb(inputImage, pixels, VIDEO_WIDTH, VIDEO_HEIGHT)
                            inputImage.close()
                        }
                        val size = VIDEO_WIDTH * VIDEO_HEIGHT * 3 / 2
                        val ptsUs = (frameIdx.toLong() * 1_000_000L) / VIDEO_FPS
                        codec.queueInputBuffer(inIdx, 0, size, ptsUs, 0)
                        queued = true
                    } else {
                        drainEncoder(waitForEos = false)
                    }
                }

                drainEncoder(waitForEos = false)
                if (frameIdx % 4 == 0 || frameIdx == totalFrames - 1) {
                    onProgress((frameIdx + 1).toFloat() / totalFrames.toFloat())
                }
            }

            // Signal End-Of-Stream via input buffer
            var eosQueued = false
            while (!eosQueued) {
                val inIdx = codec.dequeueInputBuffer(10_000L)
                if (inIdx >= 0) {
                    val eosPts = (totalFrames.toLong() * 1_000_000L) / VIDEO_FPS
                    codec.queueInputBuffer(inIdx, 0, 0, eosPts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    eosQueued = true
                } else {
                    drainEncoder(waitForEos = false)
                }
            }
            drainEncoder(waitForEos = true)
        } finally {
            if (!frameBitmap.isRecycled) frameBitmap.recycle()
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
            recycleAvatarCache(avatars)
        }

        outFile
    }

    suspend fun saveVideoToGallery(context: Context, mp4File: File): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val filename = "Chekmilog_race_${System.currentTimeMillis()}.mp4"
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, filename)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Chekmilog")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
            resolver.openOutputStream(uri)?.use { out ->
                mp4File.inputStream().use { inp -> inp.copyTo(out) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            true
        }.getOrDefault(false)
    }
}
