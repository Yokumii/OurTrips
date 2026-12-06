package cn.yokumi.ourtrips.feature.review

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import cn.yokumi.ourtrips.core.designsystem.BrandMarkCanvas
import cn.yokumi.ourtrips.core.designsystem.Danger
import cn.yokumi.ourtrips.core.designsystem.Good
import cn.yokumi.ourtrips.core.designsystem.Ink
import cn.yokumi.ourtrips.core.designsystem.InkSecondary
import cn.yokumi.ourtrips.core.designsystem.InkTertiary
import cn.yokumi.ourtrips.core.designsystem.PaperBackground
import cn.yokumi.ourtrips.core.designsystem.PaperBorder
import cn.yokumi.ourtrips.core.designsystem.PaperInlineFill
import cn.yokumi.ourtrips.core.designsystem.PaperSurface
import cn.yokumi.ourtrips.core.designsystem.TripCoverFallbackDark
import cn.yokumi.ourtrips.core.designsystem.Warn
import cn.yokumi.ourtrips.core.designsystem.parseHexColor
import cn.yokumi.ourtrips.core.geo.CityBoundary
import cn.yokumi.ourtrips.core.geo.GeoMath
import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.core.text.CurrencyText
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.core.ui.tripColor
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 回顾页全量长图离屏渲染器（对齐 iOS `ReviewLongImageExportView`）：
 * 固定采用暖纸编辑风浅色纸张（宽 408dp @ 2x = 816px），通过「先测高、后绘制」双遍流程
 * 完整渲染顶部品牌栏、照片拼贴镂空大字、统计网格、每一年/365 天日历墙、高光时刻、
 * 足迹版图与常去城市、旅程轨迹卡、双线框衬线体餐厅菜单、同行贡献与底部署名。
 */
object ReviewLongImageRenderer {
    private const val SCALE = 2f
    private const val WIDTH_DP = 408f
    private const val PADDING_DP = 20f
    private const val SECTION_GAP_DP = 24f
    private const val MAX_HEIGHT_PX = 16_000

    private fun dp(value: Float): Float = value * SCALE

    /** 离屏渲染完整回顾长图；应在后台线程调用。 */
    fun render(
        state: ReviewUiState,
        cities: List<CityBoundary>,
        assets: ReviewExportAssets,
        labels: ReviewLongImageLabels,
        locale: Locale = Locale.getDefault(),
    ): Bitmap? {
        if (state.isEmpty) return null
        val numberFormat = NumberFormat.getIntegerInstance(locale)
        val widthPx = dp(WIDTH_DP).roundToInt()

        val measuredHeight = drawDocument(
            canvas = null,
            state = state,
            cities = cities,
            assets = assets,
            labels = labels,
            locale = locale,
            numberFormat = numberFormat,
        )
        val heightPx = ceil(measuredHeight).toInt().coerceIn(1, MAX_HEIGHT_PX)
        val bitmap = createBitmap(widthPx, heightPx)
        val canvas = Canvas(bitmap)
        canvas.drawColor(PaperBackground.toArgb())

        drawDocument(
            canvas = canvas,
            state = state,
            cities = cities,
            assets = assets,
            labels = labels,
            locale = locale,
            numberFormat = numberFormat,
        )
        return bitmap
    }

    private fun drawDocument(
        canvas: Canvas?,
        state: ReviewUiState,
        cities: List<CityBoundary>,
        assets: ReviewExportAssets,
        labels: ReviewLongImageLabels,
        locale: Locale,
        numberFormat: NumberFormat,
    ): Float {
        val pad = dp(PADDING_DP)
        val contentW = dp(WIDTH_DP) - pad * 2f
        val gap = dp(SECTION_GAP_DP)
        var y = pad

        // 1. 顶部品牌栏
        y += drawTopBar(canvas, state, labels, pad, y, contentW) + dp(18f)

        // 2. 照片拼贴镂空大字标题
        y += drawHeroCutoutTitle(canvas, state, assets, labels, pad, y, contentW) + dp(18f)

        // 3. 统计网格
        y += drawStatsGrid(canvas, state, labels, numberFormat, pad, y, contentW) + gap

        // 4. 生涯「每一年」或 单年「365 天日历墙 + 高光时刻」
        if (state.isLife) {
            if (state.lifeYearRows.isNotEmpty()) {
                y += drawLifeYearsSection(canvas, state.lifeYearRows, labels, pad, y, contentW) + gap
            }
        } else {
            state.yearMosaic?.let { mosaic ->
                y += drawYearMosaicSection(canvas, mosaic, labels, pad, y, contentW) + gap
            }
            if (state.highlightItems.isNotEmpty()) {
                y += drawHighlightsSection(canvas, state.highlightItems, assets, labels, locale, pad, y, contentW) + gap
            }
        }

        // 5. 足迹版图 + 常去城市
        y += drawFootprintSection(canvas, state, cities, labels, pad, y, contentW) + gap

        // 6. 旅程轨迹卡片
        if (state.tripCards.isNotEmpty()) {
            y += drawTripCardsSection(canvas, state, assets, labels, numberFormat, pad, y, contentW) + gap
        }

        // 7. 双线框衬线体餐厅菜单
        if (state.foodMenu.courses.isNotEmpty()) {
            y += drawFoodMenuSection(canvas, state, assets, labels, locale, pad, y, contentW) + gap
        }

        // 8. 组织空间同行贡献
        if (state.isOrganization && state.memberContributions.isNotEmpty()) {
            y += drawContributionsSection(canvas, state.memberContributions, assets, labels, pad, y, contentW) + gap
        }

        // 9. 底部署名
        y += drawFooter(canvas, state, labels, pad, y, contentW) + pad
        return y
    }

    private fun drawTopBar(
        canvas: Canvas?,
        state: ReviewUiState,
        labels: ReviewLongImageLabels,
        x: Float,
        y: Float,
        w: Float,
    ): Float {
        val h = dp(18f)
        if (canvas == null) return h
        val ink3 = InkTertiary.toArgb()
        val roleSuffix = if (state.isOrganization) labels.subtitleOrg(state.memberCount) else labels.subtitlePersonal
        val subtitle = labels.subtitleFormat(state.spaceName, roleSuffix)

        val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink3
            textSize = dp(11f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val brandText = "OurTrips"
        val brandWidth = brandPaint.measureText(brandText)
        val iconSize = dp(13f)
        val centerY = y + h / 2f

        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink3
            textSize = dp(11f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val maxSubW = (w - brandWidth - iconSize - dp(16f)).coerceAtLeast(dp(60f))
        val ellipsized = TextUtils.ellipsize(subtitle, subPaint, maxSubW, TextUtils.TruncateAt.END).toString()
        canvas.drawText(ellipsized, x, baselineForCenter(centerY, subPaint), subPaint)

        BrandMarkCanvas.drawMonochromeOrbit(
            canvas = canvas,
            cx = x + w - brandWidth - dp(4f) - iconSize / 2f,
            cy = centerY,
            size = iconSize,
            color = ink3,
        )
        canvas.drawText(brandText, x + w, baselineForCenter(centerY, brandPaint), brandPaint)
        return h
    }

    private fun drawHeroCutoutTitle(
        canvas: Canvas?,
        state: ReviewUiState,
        assets: ReviewExportAssets,
        labels: ReviewLongImageLabels,
        x: Float,
        y: Float,
        w: Float,
    ): Float {
        val text = if (state.isLife) labels.lifeTitle else state.selectedYear.toString()
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ink.toArgb()
            textSize = dp(if (state.isLife) 84f else 88f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = if (state.isLife) -0.02f else -0.04f
            if (!state.isLife) fontFeatureSettings = "tnum"
        }
        val measuredW = textPaint.measureText(text)
        if (measuredW > w && measuredW > 0f) {
            textPaint.textSize *= (w / measuredW) * 0.98f
        }
        val bounds = Rect()
        textPaint.getTextBounds(text, 0, text.length, bounds)
        val h = max(bounds.height().toFloat() + dp(10f), dp(72f))
        if (canvas == null) return h

        val baseline = y + (h - bounds.height()) / 2f - bounds.top
        val collageBitmaps = state.collageMedia.take(12).mapNotNull { assets.thumbnails[it.thumbUrl] }
        if (collageBitmaps.isEmpty()) {
            canvas.drawText(text, x, baseline, textPaint)
            return h
        }

        val textRect = RectF(x, y, x + min(w, textPaint.measureText(text) + dp(8f)), y + h)
        val outerSaveId = canvas.saveLayer(textRect, null)
        try {
            // 先绘制不透明实心字形作为目标遮罩，避免 DST_IN 仅覆盖字形局部区域导致外部残留。
            canvas.drawText(text, x, baseline, textPaint)

            // 在独立图层完整绘制拼贴照片网格（饱和度微提至 1.1x），再以 SRC_IN 合成到字形内。
            val srcInPaint = Paint().apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            }
            val collageSaveId = canvas.saveLayer(textRect, srcInPaint)
            try {
                val (rows, cols) = cutoutGridDimensions(collageBitmaps.size, isLife = state.isLife)
                val cellW = textRect.width() / cols
                val cellH = textRect.height() / rows
                val satPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.1f) })
                }
                var idx = 0
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val bmp = collageBitmaps[idx % collageBitmaps.size]
                        idx += 1
                        val dst = RectF(
                            textRect.left + c * cellW,
                            textRect.top + r * cellH,
                            textRect.left + (c + 1) * cellW,
                            textRect.top + (r + 1) * cellH,
                        )
                        drawBitmapCenterCrop(canvas, bmp, dst, satPaint)
                    }
                }
            } finally {
                canvas.restoreToCount(collageSaveId)
            }
        } finally {
            canvas.restoreToCount(outerSaveId)
        }
        return h
    }

    private fun drawStatsGrid(
        canvas: Canvas?,
        state: ReviewUiState,
        labels: ReviewLongImageLabels,
        numberFormat: NumberFormat,
        x: Float,
        y: Float,
        w: Float,
    ): Float {
        val stats = state.heroStats
        if (stats.isEmpty()) return 0f
        val cols = if (stats.size <= 4) 2 else 3
        val gap = dp(8f)
        val cellW = (w - gap * (cols - 1)) / cols
        val cellH = dp(58f)
        val rows = stats.chunked(cols)
        val totalH = rows.size * cellH + (rows.size - 1) * gap
        if (canvas == null) return totalH

        val valuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ink.toArgb()
            textSize = dp(if (cols == 2) 21f else 18f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            fontFeatureSettings = "tnum"
        }
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = InkTertiary.toArgb()
            textSize = dp(10.5f)
        }

        var rowY = y
        for (row in rows) {
            for ((colIdx, stat) in row.withIndex()) {
                val cellX = x + colIdx * (cellW + gap)
                val rect = RectF(cellX, rowY, cellX + cellW, rowY + cellH)
                drawCard(canvas, rect, dp(12f))
                val (rawVal, rawLbl) = formatExportStat(stat, labels, numberFormat)
                val innerW = cellW - dp(22f)
                val valPaintFitted = TextPaint(valuePaint)
                val measured = valPaintFitted.measureText(rawVal)
                if (measured > innerW && measured > 0f) {
                    valPaintFitted.textSize = max(dp(12f), valPaintFitted.textSize * (innerW / measured))
                }
                val valText = TextUtils.ellipsize(rawVal, valPaintFitted, innerW, TextUtils.TruncateAt.END).toString()
                val lblText = TextUtils.ellipsize(rawLbl, labelPaint, innerW, TextUtils.TruncateAt.END).toString()
                canvas.drawText(valText, cellX + dp(11f), rowY + dp(29f), valPaintFitted)
                canvas.drawText(lblText, cellX + dp(11f), rowY + dp(46f), labelPaint)
            }
            rowY += cellH + gap
        }
        return totalH
    }

    private fun drawLifeYearsSection(
        canvas: Canvas?,
        rows: List<ReviewLifeYearRow>,
        labels: ReviewLongImageLabels,
        x: Float,
        y: Float,
        w: Float,
    ): Float {
        val headingH = drawSectionHeading(
            canvas = canvas,
            title = labels.sectionEveryYear,
            leads = listOf(rows.size.toString() to labels.unitYears),
            detail = null,
            x = x,
            y = y,
            w = w,
        )
        val rowH = dp(38f)
        val cardTop = y + headingH + dp(8f)
        val cardH = rows.size * rowH
        val totalH = headingH + dp(8f) + cardH
        if (canvas == null) return totalH

        drawCard(canvas, RectF(x, cardTop, x + w, cardTop + cardH), dp(14f))
        val yearPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ink.toArgb()
            textSize = dp(15f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            fontFeatureSettings = "tnum"
        }
        val summaryPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = InkSecondary.toArgb()
            textSize = dp(10.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        val dividerPaint = Paint().apply {
            color = PaperBorder.toArgb()
            strokeWidth = dp(1f)
        }

        for ((idx, row) in rows.withIndex()) {
            val rowTop = cardTop + idx * rowH
            val cy = rowTop + rowH / 2f
            canvas.drawText(row.year.toString(), x + dp(12f), baselineForCenter(cy, yearPaint), yearPaint)
            val baseSummary = labels.lifeYearSummary(row.moments, row.days, row.cities)
            val fullSummary = if (row.trips > 0) baseSummary + labels.lifeYearTripsSuffix(row.trips) else baseSummary
            canvas.drawText(fullSummary, x + w - dp(12f), baselineForCenter(cy, summaryPaint), summaryPaint)
            if (idx < rows.lastIndex) {
                canvas.drawLine(x + dp(12f), rowTop + rowH, x + w, rowTop + rowH, dividerPaint)
            }
        }
        return totalH
    }

    private fun drawYearMosaicSection(
        canvas: Canvas?,
        mosaic: ReviewYearMosaicData,
        labels: ReviewLongImageLabels,
        x: Float,
        y: Float,
        w: Float,
    ): Float {
        val headingH = drawSectionHeading(
            canvas = canvas,
            title = labels.sectionEveryDay,
            leads = emptyList(),
            detail = labels.mosaicDetail(mosaic.totalActiveDays),
            x = x,
            y = y,
            w = w,
        )
        val cardPad = dp(12f)
        val labelW = dp(28f)
        val cellGap = dp(2f)
        val cellSize = ((w - cardPad * 2f - labelW - cellGap * 30f) / 31f).coerceAtLeast(dp(5f))
        val rowGap = dp(3.5f)
        val rowsH = mosaic.months.size * cellSize + (mosaic.months.size - 1).coerceAtLeast(0) * rowGap
        val legendH = dp(16f)
        val cardH = cardPad + rowsH + dp(10f) + legendH + cardPad
        val totalH = headingH + dp(8f) + cardH
        if (canvas == null) return totalH

        val cardTop = y + headingH + dp(8f)
        drawCard(canvas, RectF(x, cardTop, x + w, cardTop + cardH), dp(14f))

        val monthPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = InkTertiary.toArgb()
            textSize = dp(9f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val emptyColor = PaperInlineFill.toArgb()
        val photoColor = Ink.toArgb()
        val wordsColor = applyAlpha(Ink.toArgb(), 0.42f)
        val tripColor = applyAlpha(Ink.toArgb(), 0.14f)
        val cellRadius = dp(2f)

        var rowY = cardTop + cardPad
        for (month in mosaic.months) {
            val cy = rowY + cellSize / 2f
            canvas.drawText(
                labels.mosaicMonthLabel(month.month),
                x + cardPad,
                baselineForCenter(cy, monthPaint),
                monthPaint,
            )
            var cellX = x + cardPad + labelW
            for (day in month.days) {
                cellPaint.color = when {
                    day.hasPhoto -> photoColor
                    day.hasWords -> wordsColor
                    day.inTrip -> tripColor
                    else -> emptyColor
                }
                canvas.drawRoundRect(
                    RectF(cellX, rowY, cellX + cellSize, rowY + cellSize),
                    cellRadius,
                    cellRadius,
                    cellPaint,
                )
                cellX += cellSize + cellGap
            }
            rowY += cellSize + rowGap
        }

        // 底部图例
        val legendY = cardTop + cardPad + rowsH + dp(10f) + legendH / 2f
        val legendItems = listOf(
            photoColor to labels.mosaicLegendPhoto,
            wordsColor to labels.mosaicLegendWords,
            tripColor to labels.mosaicLegendTrip,
        )
        val legendPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = InkTertiary.toArgb()
            textSize = dp(9.5f)
        }
        var lx = x + cardPad
        val swatch = dp(8f)
        for ((color, label) in legendItems) {
            cellPaint.color = color
            canvas.drawRoundRect(
                RectF(lx, legendY - swatch / 2f, lx + swatch, legendY + swatch / 2f),
                dp(2f),
                dp(2f),
                cellPaint,
            )
            lx += swatch + dp(4f)
            canvas.drawText(label, lx, baselineForCenter(legendY, legendPaint), legendPaint)
            lx += legendPaint.measureText(label) + dp(12f)
        }
        return totalH
    }

    private fun drawHighlightsSection(
        canvas: Canvas?,
        items: List<ReviewHighlightItem>,
        assets: ReviewExportAssets,
        labels: ReviewLongImageLabels,
        locale: Locale,
        x: Float,
        y: Float,
        w: Float,
    ): Float {
        val headingH = drawSectionHeading(canvas, labels.sectionHighlights, emptyList(), null, x, y, w)
        val gap = dp(8f)
        val colW = (w - gap) / 2f
        val artH = dp(136f)
        val cardH = dp(9f) + artH + dp(6f) + dp(46f) + dp(9f)
        val pairs = items.chunked(2)
        val gridH = pairs.size * cardH + (pairs.size - 1) * gap
        val totalH = headingH + dp(8f) + gridH
        if (canvas == null) return totalH

        val kickerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = InkTertiary.toArgb()
            textSize = dp(9.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ink.toArgb()
            textSize = dp(11.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val datePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = InkSecondary.toArgb()
            textSize = dp(10f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }

        var rowY = y + headingH + dp(8f)
        for (pair in pairs) {
            for ((colIdx, item) in pair.withIndex()) {
                val cx = x + colIdx * (colW + gap)
                val rect = RectF(cx, rowY, cx + colW, rowY + cardH)
                drawCard(canvas, rect, dp(12f))

                val artRect = RectF(cx + dp(9f), rowY + dp(9f), cx + colW - dp(9f), rowY + dp(9f) + artH)
                val bitmaps = item.photos.mapNotNull { assets.thumbnails[it.url] ?: assets.thumbnails[it.thumbUrl] }
                drawHighlightArtwork(canvas, item.layout, bitmaps, artRect)

                val innerW = colW - dp(18f)
                val kicker = when (item.kind) {
                    ReviewHighlightKind.FIRST -> labels.highlightFirst
                    ReviewHighlightKind.BUSIEST -> labels.highlightBusiest
                    ReviewHighlightKind.STREAK -> labels.highlightStreak
                    ReviewHighlightKind.LAST -> labels.highlightLast
                }
                val title = when (item.kind) {
                    ReviewHighlightKind.FIRST, ReviewHighlightKind.LAST ->
                        item.textTitle ?: labels.highlightFallbackPhoto

                    ReviewHighlightKind.BUSIEST -> labels.highlightBusiestTitle(item.count)

                    ReviewHighlightKind.STREAK -> labels.highlightStreakTitle(item.count)
                }
                val formattedDate = DateText.formatDate(item.dateKey, includeYear = false, locale = locale)
                val dateLabel = if (item.kind == ReviewHighlightKind.STREAK) {
                    labels.highlightStreakDate(formattedDate)
                } else {
                    formattedDate
                }

                val textStartY = artRect.bottom + dp(16f)
                canvas.drawText(kicker, cx + dp(9f), textStartY, kickerPaint)
                val ellipsizedTitle = TextUtils.ellipsize(
                    title,
                    titlePaint,
                    innerW,
                    TextUtils.TruncateAt.END,
                ).toString()
                canvas.drawText(ellipsizedTitle, cx + dp(9f), textStartY + dp(15f), titlePaint)
                canvas.drawText(dateLabel, cx + dp(9f), textStartY + dp(29f), datePaint)
            }
            rowY += cardH + gap
        }
        return totalH
    }

    private fun drawHighlightArtwork(
        canvas: Canvas,
        layout: ReviewHighlightLayout,
        bitmaps: List<Bitmap>,
        rect: RectF,
    ) {
        val radius = dp(9f)
        val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PaperInlineFill.toArgb() }
        canvas.drawRoundRect(rect, radius, radius, bgPaint)
        if (bitmaps.isEmpty()) return

        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.withClip(clip) {
            when (layout) {
                ReviewHighlightLayout.SINGLE -> {
                    drawBitmapCenterCrop(this, bitmaps.first(), rect, bmpPaint)
                }

                ReviewHighlightLayout.GRID -> {
                    val g = dp(2f)
                    when (val count = bitmaps.size.coerceAtMost(4)) {
                        1 -> {
                            drawBitmapCenterCrop(this, bitmaps[0], rect, bmpPaint)
                        }

                        2 -> {
                            val halfW = (rect.width() - g) / 2f
                            drawBitmapCenterCrop(
                                this,
                                bitmaps[0],
                                RectF(rect.left, rect.top, rect.left + halfW, rect.bottom),
                                bmpPaint,
                            )
                            drawBitmapCenterCrop(
                                this,
                                bitmaps[1],
                                RectF(rect.left + halfW + g, rect.top, rect.right, rect.bottom),
                                bmpPaint,
                            )
                        }

                        else -> {
                            val halfW = (rect.width() - g) / 2f
                            val halfH = (rect.height() - g) / 2f
                            for (i in 0 until 4) {
                                val bmp = bitmaps[i % count]
                                val col = i % 2
                                val row = i / 2
                                val left = rect.left + col * (halfW + g)
                                val top = rect.top + row * (halfH + g)
                                drawBitmapCenterCrop(this, bmp, RectF(left, top, left + halfW, top + halfH), bmpPaint)
                            }
                        }
                    }
                }

                ReviewHighlightLayout.STRIPS -> {
                    val g = dp(2f)
                    val count = bitmaps.size.coerceAtMost(7)
                    val stripW = (rect.width() - g * (count - 1)) / count
                    for (i in 0 until count) {
                        val left = rect.left + i * (stripW + g)
                        drawBitmapCenterCrop(
                            this,
                            bitmaps[i],
                            RectF(left, rect.top, left + stripW, rect.bottom),
                            bmpPaint,
                        )
                    }
                }
            }
        }
    }

    private fun drawFootprintSection(
        canvas: Canvas?,
        state: ReviewUiState,
        cities: List<CityBoundary>,
        labels: ReviewLongImageLabels,
        x: Float,
        y: Float,
        w: Float,
    ): Float {
        val leads = if (state.fogResult.citiesCount > 0) {
            listOf(
                state.fogResult.provincesCount.toString() to labels.unitProvinces,
                state.fogResult.citiesCount.toString() to labels.unitCities,
            )
        } else {
            emptyList()
        }
        val headingH = drawSectionHeading(canvas, labels.sectionFootprint, leads, null, x, y, w)
        val cardPad = dp(12f)
        val mapW = w - cardPad * 2f
        val mapH = dp(210f)
        val topCities = state.fogResult.topCities.take(6)
        val cityRowH = dp(20f)
        val citiesBlockH = if (topCities.isNotEmpty()) dp(10f) + topCities.size * cityRowH else 0f
        val cardH = cardPad + mapH + citiesBlockH + cardPad
        val totalH = headingH + dp(8f) + cardH
        if (canvas == null) return totalH

        val cardTop = y + headingH + dp(8f)
        drawCard(canvas, RectF(x, cardTop, x + w, cardTop + cardH), dp(14f))

        // 足迹地图画布
        val mapRect = RectF(x + cardPad, cardTop + cardPad, x + cardPad + mapW, cardTop + cardPad + mapH)
        drawFootprintMap(canvas, mapRect, state, cities)

        // 常去城市 Top 6 横条
        if (topCities.isNotEmpty()) {
            val maxCount = max(1, topCities.first().count)
            val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Ink.toArgb()
                textSize = dp(10.5f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val countPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = InkSecondary.toArgb()
                textSize = dp(10f)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
                textAlign = Paint.Align.RIGHT
            }
            val barTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PaperInlineFill.toArgb() }
            val barFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            val nameColW = dp(60f)
            val countColW = dp(46f)
            val barLeft = x + cardPad + nameColW + dp(8f)
            val barMaxW = (w - cardPad * 2f - nameColW - countColW - dp(16f)).coerceAtLeast(dp(60f))
            val barH = dp(7f)

            var cy = mapRect.bottom + dp(10f) + cityRowH / 2f
            for (city in topCities) {
                val ratio = city.count.toFloat() / maxCount.toFloat()
                val name = TextUtils.ellipsize(city.name, namePaint, nameColW, TextUtils.TruncateAt.END).toString()
                canvas.drawText(name, x + cardPad, baselineForCenter(cy, namePaint), namePaint)

                canvas.drawRoundRect(
                    RectF(barLeft, cy - barH / 2f, barLeft + barMaxW, cy + barH / 2f),
                    barH / 2f,
                    barH / 2f,
                    barTrackPaint,
                )
                barFillPaint.color = applyAlpha(Ink.toArgb(), 0.28f + 0.55f * ratio)
                val fillW = max(dp(8f), barMaxW * ratio)
                canvas.drawRoundRect(
                    RectF(barLeft, cy - barH / 2f, barLeft + fillW, cy + barH / 2f),
                    barH / 2f,
                    barH / 2f,
                    barFillPaint,
                )
                canvas.drawText(
                    labels.footprintCityCount(city.count),
                    x + w - cardPad,
                    baselineForCenter(cy, countPaint),
                    countPaint,
                )
                cy += cityRowH
            }
        }
        return totalH
    }

    private fun drawFootprintMap(canvas: Canvas, rect: RectF, state: ReviewUiState, cities: List<CityBoundary>) {
        val radius = dp(12f)
        val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PaperInlineFill.toArgb() }
        canvas.drawRoundRect(rect, radius, radius, bgPaint)

        val projection = FootprintProjection.create(
            widthPx = rect.width(),
            heightPx = rect.height(),
            paddingPx = dp(12f),
            cities = cities,
            weights = state.fogResult.weights,
            trips = state.filteredTrips,
            placeCoordinates = state.visitedCoordinates,
            fitToVisited = true,
        )

        canvas.withClip(clip) {
            translate(rect.left, rect.top)

            val weights = state.fogResult.weights
            val maxWeight = (weights.values.maxOrNull() ?: 1).coerceAtLeast(1)
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = PaperBorder.toArgb()
                strokeWidth = dp(0.6f)
            }
            val unlitFill = applyAlpha(PaperBorder.toArgb(), 0.55f)
            val litColor = Ink.toArgb()

            for (city in cities) {
                val weight = weights[city.id]
                fillPaint.color = if (weight != null) {
                    val ratio = (weight.toFloat() / maxWeight.toFloat()).coerceIn(0f, 1f)
                    val alpha = 0.25f + 0.6f * ratio
                    applyAlpha(litColor, alpha)
                } else {
                    unlitFill
                }
                for (polygon in city.polygons) {
                    val ring = polygon.firstOrNull() ?: continue
                    if (ring.size < 3) continue
                    val path = Path()
                    val first = projection.project(ring[0].first, ring[0].second)
                    path.moveTo(first.x, first.y)
                    for (i in 1 until ring.size) {
                        val pt = projection.project(ring[i].first, ring[i].second)
                        path.lineTo(pt.x, pt.y)
                    }
                    path.close()
                    drawPath(path, fillPaint)
                    drawPath(path, strokePaint)
                }
            }

            // 旅程轨迹线
            val routePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val dashEffect = DashPathEffect(floatArrayOf(dp(4f), dp(3f)), 0f)
            for (trip in state.filteredTrips) {
                val tint = tripColor(trip, state.availableYears).toArgb()
                for (seg in trip.segments) {
                    val coords = GeoMath.coordinates(seg)
                    if (coords.size < 2) continue
                    val isDashed = seg.straight || seg.mode == RouteMode.PLANE || seg.mode == RouteMode.FERRY
                    routePaint.color = applyAlpha(tint, if (isDashed) 0.72f else 0.88f)
                    routePaint.strokeWidth = dp(if (isDashed) 1.3f else 1.8f)
                    routePaint.pathEffect = if (isDashed) dashEffect else null
                    val path = Path()
                    val p0 = projection.project(coords[0].longitude, coords[0].latitude)
                    path.moveTo(p0.x, p0.y)
                    for (i in 1 until coords.size) {
                        val pt = projection.project(coords[i].longitude, coords[i].latitude)
                        path.lineTo(pt.x, pt.y)
                    }
                    drawPath(path, routePaint)
                }
            }

            // 到访地点圆点
            val dotFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = PaperSurface.toArgb()
            }
            val dotStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = Ink.toArgb()
                strokeWidth = dp(1.2f)
            }
            for (coord in state.visitedCoordinates) {
                val pt = projection.project(coord.longitude, coord.latitude)
                drawCircle(pt.x, pt.y, dp(2.4f), dotFill)
                drawCircle(pt.x, pt.y, dp(2.4f), dotStroke)
            }
        }
    }

    private fun drawTripCardsSection(
        canvas: Canvas?,
        state: ReviewUiState,
        assets: ReviewExportAssets,
        labels: ReviewLongImageLabels,
        numberFormat: NumberFormat,
        x: Float,
        y: Float,
        w: Float,
    ): Float {
        val headingH = drawSectionHeading(
            canvas = canvas,
            title = labels.sectionTrips,
            leads = listOf(
                state.tripCards.size.toString() to labels.unitTripTimes,
                state.totalTripDays.toString() to labels.unitDaysOnRoad,
            ),
            detail = null,
            x = x,
            y = y,
            w = w,
        )
        val isSingle = state.tripCards.size == 1
        val gap = dp(8f)
        val colW = if (isSingle) w else (w - gap) / 2f
        val cardH = dp(if (isSingle) 176f else 132f)
        val pairs = if (isSingle) listOf(state.tripCards) else state.tripCards.chunked(2)
        val gridH = pairs.size * cardH + (pairs.size - 1) * gap
        val totalH = headingH + dp(8f) + gridH
        if (canvas == null) return totalH

        val datePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = applyAlpha(PaperSurface.toArgb(), 0.9f)
            textSize = dp(9.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PaperSurface.toArgb()
            textSize = dp(12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = applyAlpha(PaperSurface.toArgb(), 0.78f)
            textSize = dp(9.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        var rowY = y + headingH + dp(8f)
        for (pair in pairs) {
            for ((colIdx, card) in pair.withIndex()) {
                val cx = x + colIdx * (colW + gap)
                val rect = RectF(cx, rowY, cx + colW, rowY + cardH)
                val radius = dp(13f)
                val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }

                canvas.withClip(clip) {
                    val coverBitmap = card.cover?.let { assets.thumbnails[it.url] ?: assets.thumbnails[it.thumbUrl] }
                    if (coverBitmap != null) {
                        drawBitmapCenterCrop(this, coverBitmap, rect, bmpPaint)
                    } else {
                        val tint = tripColor(card.trip, state.availableYears).toArgb()
                        val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            shader = LinearGradient(
                                rect.left,
                                rect.top,
                                rect.right,
                                rect.bottom,
                                applyAlpha(tint, 0.78f),
                                TripCoverFallbackDark.toArgb(),
                                Shader.TileMode.CLAMP,
                            )
                        }
                        drawRect(rect, fallbackPaint)
                    }

                    // 顶部轻压暗 + 底部渐变遮罩确保白字与白线可读
                    val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(
                            rect.left,
                            rect.top,
                            rect.left,
                            rect.bottom,
                            intArrayOf(0x40000000, 0x18000000, 0xB8000000.toInt()),
                            floatArrayOf(0f, 0.45f, 1f),
                            Shader.TileMode.CLAMP,
                        )
                    }
                    drawRect(rect, scrimPaint)

                    // 悬浮白色路线剪影
                    if (card.routeGlyphLines.isNotEmpty()) {
                        val hPad = dp(if (isSingle) 64f else 22f)
                        val glyphRect = RectF(
                            rect.left + hPad,
                            rect.top + dp(20f),
                            rect.right - hPad,
                            rect.bottom - dp(38f),
                        )
                        drawTripRouteGlyph(this, card.routeGlyphLines, glyphRect)
                    }

                    val textPad = dp(10f)
                    val innerW = colW - textPad * 2f
                    drawText(card.shortDateLabel, rect.left + textPad, rect.top + textPad + dp(9f), datePaint)

                    val ellipsizedTitle =
                        TextUtils.ellipsize(card.trip.title, titlePaint, innerW, TextUtils.TruncateAt.END)
                            .toString()
                    val km = card.trip.totalKm.roundToInt()
                    val metaText = if (km > 0) {
                        labels.tripMetaDaysKm(card.trip.dayCount, numberFormat.format(km))
                    } else {
                        labels.tripMetaDays(card.trip.dayCount)
                    }
                    drawText(ellipsizedTitle, rect.left + textPad, rect.bottom - textPad - dp(14f), titlePaint)
                    drawText(metaText, rect.left + textPad, rect.bottom - textPad, metaPaint)
                }
            }
            rowY += cardH + gap
        }
        return totalH
    }

    private fun drawTripRouteGlyph(
        canvas: Canvas,
        lines: List<List<cn.yokumi.ourtrips.core.geo.LatLng>>,
        rect: RectF,
    ) {
        val allPts = lines.flatten()
        if (allPts.size < 2 || rect.width() <= 0f || rect.height() <= 0f) return
        val minLng = allPts.minOf { it.longitude }
        val maxLng = allPts.maxOf { it.longitude }
        val minLat = allPts.minOf { it.latitude }
        val maxLat = allPts.maxOf { it.latitude }
        val spanLng = max(maxLng - minLng, 0.001)
        val spanLat = max(maxLat - minLat, 0.001)
        val scale = min(rect.width() / spanLng, rect.height() / spanLat)
        val ox = rect.left + (rect.width() - spanLng * scale).toFloat() / 2f
        val oy = rect.top + (rect.height() - spanLat * scale).toFloat() / 2f

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = applyAlpha(PaperSurface.toArgb(), 0.94f)
            strokeWidth = dp(2.1f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        for (line in lines) {
            if (line.size < 2) continue
            val path = Path()
            for ((idx, pt) in line.withIndex()) {
                val px = ox + ((pt.longitude - minLng) * scale).toFloat()
                val py = oy + ((maxLat - pt.latitude) * scale).toFloat()
                if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            canvas.drawPath(path, strokePaint)
        }
    }

    private fun drawFoodMenuSection(
        canvas: Canvas?,
        state: ReviewUiState,
        assets: ReviewExportAssets,
        labels: ReviewLongImageLabels,
        locale: Locale,
        x: Float,
        y: Float,
        w: Float,
    ): Float {
        val menu = state.foodMenu
        val padH = dp(14f)
        val padV = dp(16f)
        val headerH = dp(56f)
        val courseHeaderH = dp(22f)
        val dishRowH = dp(42f)
        val courseGap = dp(14f)

        var innerH = headerH
        for (course in menu.courses) {
            innerH += courseGap + courseHeaderH + dp(6f) + course.items.size * dishRowH
        }
        val totalH = padV * 2f + innerH
        if (canvas == null) return totalH

        // 双线框暖纸菜单底卡
        val outerRect = RectF(x, y, x + w, y + totalH)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PaperInlineFill.toArgb() }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = PaperBorder.toArgb()
            strokeWidth = dp(1f)
        }
        canvas.drawRoundRect(outerRect, dp(16f), dp(16f), bgPaint)
        canvas.drawRoundRect(outerRect, dp(16f), dp(16f), borderPaint)
        val innerBorderRect = RectF(x + dp(4.5f), y + dp(4.5f), x + w - dp(4.5f), y + totalH - dp(4.5f))
        canvas.drawRoundRect(innerBorderRect, dp(11f), dp(11f), borderPaint)

        // 菜单头部
        val centerX = x + w / 2f
        val spanText = menu.yearSpanLabel ?: state.selectedYear?.toString().orEmpty()
        val spanPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = InkTertiary.toArgb()
            textSize = dp(9.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.15f
        }
        val spanY = y + padV + dp(10f)
        if (spanText.isNotEmpty()) {
            val spanW = spanPaint.measureText(spanText)
            val rulePaint = Paint().apply {
                color = applyAlpha(InkTertiary.toArgb(), 0.5f)
                strokeWidth = dp(0.75f)
            }
            val ruleY = spanY - dp(3.5f)
            canvas.drawLine(centerX - spanW / 2f - dp(32f), ruleY, centerX - spanW / 2f - dp(8f), ruleY, rulePaint)
            canvas.drawLine(centerX + spanW / 2f + dp(8f), ruleY, centerX + spanW / 2f + dp(32f), ruleY, rulePaint)
            canvas.drawText(spanText, centerX, spanY, spanPaint)
        }

        val menuTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ink.toArgb()
            textSize = dp(20f)
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = if (labels.isChinese) 0.25f else 0.05f
        }
        canvas.drawText(
            if (state.isLife) labels.menuTitleLife else labels.menuTitleYear,
            centerX,
            y + padV + dp(35f),
            menuTitlePaint,
        )

        val menuSubPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = InkSecondary.toArgb()
            textSize = dp(10f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        val subLine = if (menu.citiesCount > 1) {
            labels.menuDishesCities(menu.total, menu.citiesCount)
        } else {
            labels.menuDishes(menu.total)
        }
        canvas.drawText(subLine, centerX, y + padV + dp(51f), menuSubPaint)

        // 菜品分组
        val courseTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ink.toArgb()
            textSize = dp(13.5f)
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            letterSpacing = if (labels.isChinese) 0.14f else 0.03f
        }
        val courseCountPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = InkTertiary.toArgb()
            textSize = dp(10f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        val dishTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = dp(11.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val dishMetaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = InkTertiary.toArgb()
            textSize = dp(9.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val cityPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = InkSecondary.toArgb()
            textSize = dp(10f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val leaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = applyAlpha(InkTertiary.toArgb(), 0.45f)
            strokeWidth = dp(1f)
            pathEffect = DashPathEffect(floatArrayOf(dp(1f), dp(3.5f)), 0f)
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val plateBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PaperSurface.toArgb() }
        val grayscalePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }
        val normalBmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        var cy = y + padV + headerH
        for (course in menu.courses) {
            cy += courseGap
            val headerMid = cy + courseHeaderH / 2f
            dotPaint.color = when (course.kind) {
                ReviewFoodCourseKind.SIGNATURE -> Good.toArgb()
                ReviewFoodCourseKind.DAILY -> Warn.toArgb()
                ReviewFoodCourseKind.AVOID -> Danger.toArgb()
            }
            canvas.drawCircle(x + padH + dp(2.5f), headerMid, dp(2.5f), dotPaint)
            val courseTitle = when (course.kind) {
                ReviewFoodCourseKind.SIGNATURE -> labels.menuCourseSignature
                ReviewFoodCourseKind.DAILY -> labels.menuCourseDaily
                ReviewFoodCourseKind.AVOID -> labels.menuCourseAvoid
            }
            val titleX = x + padH + dp(11f)
            canvas.drawText(courseTitle, titleX, baselineForCenter(headerMid, courseTitlePaint), courseTitlePaint)
            val countText = labels.menuDishes(course.items.size)
            canvas.drawText(countText, x + w - padH, baselineForCenter(headerMid, courseCountPaint), courseCountPaint)

            val ruleStart = titleX + courseTitlePaint.measureText(courseTitle) + dp(8f)
            val ruleEnd = x + w - padH - courseCountPaint.measureText(countText) - dp(8f)
            if (ruleEnd > ruleStart) {
                canvas.drawLine(ruleStart, headerMid, ruleEnd, headerMid, borderPaint)
            }
            cy += courseHeaderH + dp(6f)

            for (dish in course.items) {
                val rowMid = cy + dishRowH / 2f
                val plateRadius = dp(17f)
                val plateCx = x + padH + plateRadius
                canvas.drawCircle(plateCx, rowMid, plateRadius, plateBgPaint)
                val thumbBmp = dish.thumb?.thumbUrl?.let { assets.thumbnails[it] }
                if (thumbBmp != null) {
                    val photoRadius = plateRadius - dp(2f)
                    val photoRect = RectF(
                        plateCx - photoRadius,
                        rowMid - photoRadius,
                        plateCx + photoRadius,
                        rowMid + photoRadius,
                    )
                    val circleClip = Path().apply { addCircle(plateCx, rowMid, photoRadius, Path.Direction.CW) }
                    canvas.withClip(circleClip) {
                        drawBitmapCenterCrop(
                            this,
                            thumbBmp,
                            photoRect,
                            if (course.isAvoid) grayscalePaint else normalBmpPaint,
                        )
                    }
                }
                canvas.drawCircle(plateCx, rowMid, plateRadius, borderPaint)

                val textLeft = plateCx + plateRadius + dp(8f)
                val rightEdge = x + w - padH
                val cityWidth = if (dish.displayCity.isNotEmpty()) cityPaint.measureText(dish.displayCity) else 0f
                val maxTitleW = (rightEdge - textLeft - if (cityWidth > 0f) cityWidth + dp(18f) else 0f)
                    .coerceAtLeast(dp(60f))

                val rawTitle = if (dish.dishItems.isNotEmpty()) {
                    dish.dishItems.joinToString("、")
                } else {
                    dish.fallbackPlaceName ?: labels.foodDefaultTitle
                }
                dishTitlePaint.color = if (course.isAvoid) InkSecondary.toArgb() else Ink.toArgb()
                dishTitlePaint.isStrikeThruText = course.isAvoid
                val ellipsizedDish = TextUtils.ellipsize(rawTitle, dishTitlePaint, maxTitleW, TextUtils.TruncateAt.END)
                    .toString()
                canvas.drawText(ellipsizedDish, textLeft, rowMid - dp(2f), dishTitlePaint)
                dishTitlePaint.isStrikeThruText = false

                val datePart = DateText.formatDate(dish.moment.dateKey, includeYear = state.isLife, locale = locale)
                val pricePart = dish.perPersonAmount?.takeIf { it > 0.0 }?.let { per ->
                    val formatted = CurrencyText.formatCurrency(per, dish.currency)
                    if (dish.peopleCount > 1) labels.foodPerPerson(formatted) else formatted
                }
                val metaLine = if (pricePart != null) "$datePart  $pricePart" else datePart
                canvas.drawText(metaLine, textLeft, rowMid + dp(12f), dishMetaPaint)

                if (dish.displayCity.isNotEmpty()) {
                    val leaderStart = textLeft + dishTitlePaint.measureText(ellipsizedDish) + dp(8f)
                    val leaderEnd = rightEdge - cityWidth - dp(6f)
                    if (leaderEnd > leaderStart + dp(6f)) {
                        canvas.drawLine(leaderStart, rowMid - dp(5f), leaderEnd, rowMid - dp(5f), leaderPaint)
                    }
                    canvas.drawText(dish.displayCity, rightEdge, rowMid - dp(2f), cityPaint)
                }
                cy += dishRowH
            }
        }
        return totalH
    }

    private fun drawContributionsSection(
        canvas: Canvas?,
        rows: List<ReviewMemberContribution>,
        assets: ReviewExportAssets,
        labels: ReviewLongImageLabels,
        x: Float,
        y: Float,
        w: Float,
    ): Float {
        val headingH = drawSectionHeading(
            canvas = canvas,
            title = labels.sectionContributions,
            leads = emptyList(),
            detail = labels.contributionsMembers(rows.size),
            x = x,
            y = y,
            w = w,
        )
        val cardPad = dp(12f)
        val rowH = dp(44f)
        val rowGap = dp(10f)
        val cardH = cardPad * 2f + rows.size * rowH + (rows.size - 1).coerceAtLeast(0) * rowGap
        val totalH = headingH + dp(8f) + cardH
        if (canvas == null) return totalH

        val cardTop = y + headingH + dp(8f)
        drawCard(canvas, RectF(x, cardTop, x + w, cardTop + cardH), dp(14f))

        val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ink.toArgb()
            textSize = dp(11.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = InkSecondary.toArgb()
            textSize = dp(10f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val spendPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ink.toArgb()
            textSize = dp(10f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PaperInlineFill.toArgb() }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        var ry = cardTop + cardPad
        val barMaxW = w - cardPad * 2f
        val barH = dp(5f)
        for (row in rows) {
            val avatarRadius = dp(14f)
            val avatarCx = x + cardPad + avatarRadius
            val avatarCy = ry + avatarRadius
            val memberColor = parseHexColor(row.member.avatarColor, fallback = Ink).toArgb()
            val avatarBmp = assets.avatars[row.member.email]
            if (avatarBmp != null) {
                val clip = Path().apply { addCircle(avatarCx, avatarCy, avatarRadius, Path.Direction.CW) }
                canvas.withClip(clip) {
                    drawBitmapCenterCrop(
                        this,
                        avatarBmp,
                        RectF(
                            avatarCx - avatarRadius,
                            avatarCy - avatarRadius,
                            avatarCx + avatarRadius,
                            avatarCy + avatarRadius,
                        ),
                        bmpPaint,
                    )
                }
            } else {
                fillPaint.color = memberColor
                canvas.drawCircle(avatarCx, avatarCy, avatarRadius, fillPaint)
                val initial = row.member.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
                val initialPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = PaperSurface.toArgb()
                    textSize = dp(12f)
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText(initial, avatarCx, baselineForCenter(avatarCy, initialPaint), initialPaint)
            }

            val textX = avatarCx + avatarRadius + dp(8f)
            canvas.drawText(row.member.name, textX, ry + dp(12f), namePaint)
            canvas.drawText(labels.contributionsRowMeta(row.moments, row.photos), textX, ry + dp(25f), metaPaint)

            // 右侧多币种花费（最多展示前 2 个币种以防纵向溢出）
            val spendLines = row.spendingTotals.take(2)
            for ((idx, total) in spendLines.withIndex()) {
                canvas.drawText(
                    CurrencyText.formatCurrency(total.total, total.currency),
                    x + w - cardPad,
                    ry + dp(12f) + idx * dp(13f),
                    spendPaint,
                )
            }

            val barTop = ry + dp(34f)
            canvas.drawRoundRect(
                RectF(x + cardPad, barTop, x + cardPad + barMaxW, barTop + barH),
                barH / 2f,
                barH / 2f,
                trackPaint,
            )
            fillPaint.color = applyAlpha(memberColor, 0.85f)
            val fillW = max(dp(12f), barMaxW * row.share.coerceIn(0.06f, 1f))
            canvas.drawRoundRect(
                RectF(x + cardPad, barTop, x + cardPad + fillW, barTop + barH),
                barH / 2f,
                barH / 2f,
                fillPaint,
            )
            ry += rowH + rowGap
        }
        return totalH
    }

    private fun drawFooter(
        canvas: Canvas?,
        state: ReviewUiState,
        labels: ReviewLongImageLabels,
        x: Float,
        y: Float,
        w: Float,
    ): Float {
        val h = dp(18f)
        if (canvas == null) return h
        val centerY = y + h / 2f
        val leftPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = InkTertiary.toArgb()
            textSize = dp(10f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val rightPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = InkTertiary.toArgb()
            textSize = dp(10f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(state.spaceName, x, baselineForCenter(centerY, leftPaint), leftPaint)
        val rightText = if (state.isLife) labels.footerLife else labels.footerYear(state.selectedYear ?: 0)
        canvas.drawText(rightText, x + w, baselineForCenter(centerY, rightPaint), rightPaint)
        return h
    }

    private fun drawSectionHeading(
        canvas: Canvas?,
        title: String,
        leads: List<Pair<String, String>>,
        detail: String?,
        x: Float,
        y: Float,
        w: Float,
    ): Float {
        val h = dp(20f)
        if (canvas == null) return h
        val cy = y + h / 2f
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ink.toArgb()
            textSize = dp(14f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(title, x, baselineForCenter(cy, titlePaint), titlePaint)

        if (leads.isNotEmpty()) {
            val valPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Ink.toArgb()
                textSize = dp(12f)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textAlign = Paint.Align.RIGHT
            }
            val unitPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = InkTertiary.toArgb()
                textSize = dp(10f)
                textAlign = Paint.Align.RIGHT
            }
            var rx = x + w
            for ((value, unit) in leads.asReversed()) {
                canvas.drawText(unit, rx, baselineForCenter(cy, unitPaint), unitPaint)
                rx -= unitPaint.measureText(unit) + dp(2f)
                canvas.drawText(value, rx, baselineForCenter(cy, valPaint), valPaint)
                rx -= valPaint.measureText(value) + dp(10f)
            }
        } else if (!detail.isNullOrEmpty()) {
            val detailPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = InkTertiary.toArgb()
                textSize = dp(10.5f)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
                textAlign = Paint.Align.RIGHT
            }
            canvas.drawText(detail, x + w, baselineForCenter(cy, detailPaint), detailPaint)
        }
        return h
    }

    private fun drawCard(canvas: Canvas, rect: RectF, radius: Float) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PaperSurface.toArgb() }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = PaperBorder.toArgb()
            strokeWidth = dp(1f)
        }
        canvas.drawRoundRect(rect, radius, radius, fill)
        canvas.drawRoundRect(rect, radius, radius, stroke)
    }

    private fun drawBitmapCenterCrop(canvas: Canvas, bitmap: Bitmap, dst: RectF, paint: Paint) {
        val srcAspect = bitmap.width.toFloat() / max(1, bitmap.height).toFloat()
        val dstAspect = dst.width() / max(1f, dst.height())
        val src = if (srcAspect > dstAspect) {
            val cropW = (bitmap.height * dstAspect).roundToInt().coerceIn(1, bitmap.width)
            val left = (bitmap.width - cropW) / 2
            Rect(left, 0, left + cropW, bitmap.height)
        } else {
            val cropH = (bitmap.width / dstAspect).roundToInt().coerceIn(1, bitmap.height)
            val top = (bitmap.height - cropH) / 2
            Rect(0, top, bitmap.width, top + cropH)
        }
        canvas.drawBitmap(bitmap, src, dst, paint)
    }

    private fun baselineForCenter(centerY: Float, paint: Paint): Float =
        centerY - (paint.ascent() + paint.descent()) / 2f

    private fun applyAlpha(argb: Int, alphaFraction: Float): Int {
        val alpha = ((argb ushr 24) * alphaFraction).roundToInt().coerceIn(0, 255)
        return (alpha shl 24) or (argb and 0x00FFFFFF)
    }
}
