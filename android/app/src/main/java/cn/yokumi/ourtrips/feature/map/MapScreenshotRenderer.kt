package cn.yokumi.ourtrips.feature.map

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.CharcoalBackground
import cn.yokumi.ourtrips.core.designsystem.CharcoalBorder
import cn.yokumi.ourtrips.core.designsystem.CharcoalInk
import cn.yokumi.ourtrips.core.designsystem.CharcoalInkSecondary
import cn.yokumi.ourtrips.core.designsystem.Ink
import cn.yokumi.ourtrips.core.designsystem.InkSecondary
import cn.yokumi.ourtrips.core.designsystem.PaperBackground
import cn.yokumi.ourtrips.core.designsystem.PaperBorder
import cn.yokumi.ourtrips.core.designsystem.colorForYear
import cn.yokumi.ourtrips.core.geo.FogOfWarResult
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 地图截图分享卡的元数据，字段完整对齐 iOS `MapScreenshotRenderer.Metadata`。 */
data class MapScreenshotMetadata(
    val spaceName: String,
    val selectedYear: Int?,
    val availableYears: List<Int>,
    val placesCount: Int,
    val momentsCount: Int,
    val tripsCount: Int,
    val drivingKm: Int,
    val showFog: Boolean,
    val fogProvincesCount: Int,
    val fogCitiesCount: Int,
    val isMapbox: Boolean,
    val isDark: Boolean,
) {
    /** 底部年份色点图例最多展示最近 8 个年份（升序）。 */
    fun legendYears(): List<Int> = availableYears.sorted().takeLast(MAX_LEGEND_YEARS)

    /** 构造头部统计摘要文本（年份范围 · 地点 · 记录 · 旅程 · 自驾里程 · 点亮省市）。 */
    fun formatStats(labels: MapScreenshotLabels, locale: Locale = Locale.getDefault()): String {
        val formatter = NumberFormat.getIntegerInstance(locale)
        val parts = mutableListOf<String>()
        if (selectedYear != null) {
            parts += selectedYear.toString()
        } else if (availableYears.isNotEmpty()) {
            val first = availableYears.min()
            val last = availableYears.max()
            parts += if (first == last) "$first" else "$first–$last"
        }
        parts += labels.placesCount(placesCount)
        parts += labels.momentsCount(momentsCount)
        if (tripsCount > 0) {
            parts += labels.tripsCount(tripsCount)
        }
        if (drivingKm > 0) {
            parts += labels.drivingKm(formatter.format(drivingKm))
        }
        if (showFog && fogCitiesCount > 0) {
            parts += labels.fogStats(fogProvincesCount, fogCitiesCount)
        }
        return parts.joinToString(" · ")
    }

    companion object {
        private const val MAX_LEGEND_YEARS = 8

        /** 根据当前空间快照、年份筛选与迷雾结果推导分享卡统计数据。 */
        fun fromSnapshot(
            snapshot: SpaceSnapshotDTO,
            selectedYear: Int?,
            availableYears: List<Int>,
            showFog: Boolean,
            fogResult: FogOfWarResult?,
            isMapbox: Boolean,
            isDark: Boolean,
        ): MapScreenshotMetadata {
            val filteredMoments = if (selectedYear == null) {
                snapshot.moments
            } else {
                snapshot.moments.filter { it.year == selectedYear }
            }
            val filteredTrips = if (selectedYear == null) {
                snapshot.trips
            } else {
                snapshot.trips.filter { it.coversYear(selectedYear) }
            }
            val filteredPlaceCount = if (selectedYear == null) {
                snapshot.places.size
            } else {
                buildSet {
                    for (moment in filteredMoments) {
                        moment.placeId?.let(::add)
                    }
                    for (trip in filteredTrips) {
                        addAll(trip.placeIds)
                    }
                }.size
            }
            val drivingKm = filteredTrips.sumOf { it.drivingKm }.roundToInt()
            return MapScreenshotMetadata(
                spaceName = snapshot.space.name,
                selectedYear = selectedYear,
                availableYears = availableYears,
                placesCount = filteredPlaceCount,
                momentsCount = filteredMoments.size,
                tripsCount = filteredTrips.size,
                drivingKm = drivingKm,
                showFog = showFog,
                fogProvincesCount = fogResult?.provincesCount ?: 0,
                fogCitiesCount = fogResult?.citiesCount ?: 0,
                isMapbox = isMapbox,
                isDark = isDark,
            )
        }
    }
}

/** 本地化文案集合，便于纯 Kotlin 单元测试与多语言渲染。 */
data class MapScreenshotLabels(
    val titleForSpace: (String) -> String,
    val placesCount: (Int) -> String,
    val momentsCount: (Int) -> String,
    val tripsCount: (Int) -> String,
    val drivingKm: (String) -> String,
    val fogStats: (Int, Int) -> String,
    val vectorAttribution: String,
) {
    companion object {
        fun fromResources(resources: Resources): MapScreenshotLabels = MapScreenshotLabels(
            titleForSpace = { spaceName -> resources.getString(R.string.map_screenshot_title_format, spaceName) },
            placesCount = { count -> resources.getString(R.string.map_screenshot_places, count) },
            momentsCount = { count -> resources.getString(R.string.map_screenshot_moments, count) },
            tripsCount = { count -> resources.getString(R.string.map_screenshot_trips, count) },
            drivingKm = { km -> resources.getString(R.string.map_screenshot_driving_km, km) },
            fogStats = { provinces, cities -> resources.getString(R.string.map_fog_stats, provinces, cities) },
            vectorAttribution = resources.getString(R.string.map_screenshot_vector_attribution),
        )
    }
}

/**
 * 暖纸编辑风地图截图分享卡离屏合成器（对齐 iOS `MapScreenshotRenderer` 与 Web `screenshot.ts`）：
 * 顶部空间标题与统计摘要、圆角描边地图主体、年份色点图例条与底部署名归属栏。
 */
object MapScreenshotRenderer {
    private const val SCALE = 3f
    private const val CARD_WIDTH_DP = 420f
    private const val PADDING_DP = 16f
    private const val SECTION_GAP_DP = 12f
    private const val IMAGE_CORNER_DP = 14f
    private const val MAX_IMAGE_HEIGHT_DP = 560f
    private const val MIN_ASPECT = 0.55f
    private const val MAX_ASPECT = 1.5f
    private const val MAPBOX_ATTRIBUTION = "© Mapbox © OpenStreetMap"

    private fun dp(value: Float): Float = value * SCALE

    /** 离屏合成高分辨率分享卡片位图；应在后台线程调用。 */
    fun composeCard(
        mapBitmap: Bitmap,
        metadata: MapScreenshotMetadata,
        labels: MapScreenshotLabels,
        locale: Locale = Locale.getDefault(),
    ): Bitmap? {
        if (mapBitmap.width <= 0 || mapBitmap.height <= 0) return null

        val cardWidthPx = dp(CARD_WIDTH_DP).roundToInt()
        val padPx = dp(PADDING_DP)
        val contentWidthPx = cardWidthPx - padPx * 2f
        val gapPx = dp(SECTION_GAP_DP)

        val paperBg = (if (metadata.isDark) CharcoalBackground else PaperBackground).toArgb()
        val borderColor = (if (metadata.isDark) CharcoalBorder else PaperBorder).toArgb()
        val inkColor = (if (metadata.isDark) CharcoalInk else Ink).toArgb()
        val inkMuted = (if (metadata.isDark) CharcoalInkSecondary else InkSecondary).toArgb()

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            textSize = dp(18f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val statsPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkMuted
            textSize = dp(11f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val titleText = labels.titleForSpace(metadata.spaceName)
        val statsText = metadata.formatStats(labels, locale)
        val titleLayout = buildStaticLayout(titleText, titlePaint, contentWidthPx.roundToInt())
        val statsLayout = buildStaticLayout(statsText, statsPaint, contentWidthPx.roundToInt())

        val aspect = (mapBitmap.width.toFloat() / max(1, mapBitmap.height).toFloat())
            .coerceIn(MIN_ASPECT, MAX_ASPECT)
        val imageHeightPx = min(dp(MAX_IMAGE_HEIGHT_DP), contentWidthPx / aspect)

        val legendYears = metadata.legendYears()
        val legendHeightPx = if (legendYears.isNotEmpty()) dp(16f) else 0f
        val footerHeightPx = dp(18f)

        val totalHeightPx = ceil(
            padPx +
                titleLayout.height +
                dp(4f) +
                statsLayout.height +
                gapPx +
                imageHeightPx +
                (if (legendYears.isNotEmpty()) gapPx + legendHeightPx else 0f) +
                gapPx +
                footerHeightPx +
                padPx,
        ).toInt().coerceAtLeast(1)

        val output = createBitmap(cardWidthPx, totalHeightPx)
        val canvas = Canvas(output)
        canvas.drawColor(paperBg)

        var y = padPx

        // 1. 头部：标题与统计摘要
        canvas.withTranslation(padPx, y) {
            titleLayout.draw(this)
        }
        y += titleLayout.height + dp(4f)

        canvas.withTranslation(padPx, y) {
            statsLayout.draw(this)
        }
        y += statsLayout.height + gapPx

        // 2. 地图主体（CenterCrop 裁切至 14dp 圆角矩形 + 1dp 边框）
        val imageRect = RectF(padPx, y, padPx + contentWidthPx, y + imageHeightPx)
        val cornerPx = dp(IMAGE_CORNER_DP)
        val clipPath = Path().apply { addRoundRect(imageRect, cornerPx, cornerPx, Path.Direction.CW) }
        val srcRect = centerCropRect(
            srcWidth = mapBitmap.width,
            srcHeight = mapBitmap.height,
            dstWidth = imageRect.width(),
            dstHeight = imageRect.height(),
        )
        canvas.withClip(clipPath) {
            drawBitmap(mapBitmap, srcRect, imageRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = borderColor
            strokeWidth = dp(1f)
        }
        canvas.drawRoundRect(imageRect, cornerPx, cornerPx, borderPaint)
        y += imageHeightPx

        // 3. 年份色点图例条
        if (legendYears.isNotEmpty()) {
            y += gapPx
            drawYearLegend(
                canvas = canvas,
                years = legendYears,
                allYears = metadata.availableYears,
                selectedYear = metadata.selectedYear,
                startX = padPx,
                centerY = y + legendHeightPx / 2f,
                inkColor = inkColor,
                inkMuted = inkMuted,
            )
            y += legendHeightPx
        }

        // 4. 底部署名与地图归属
        y += gapPx
        drawFooter(
            canvas = canvas,
            startX = padPx,
            endX = padPx + contentWidthPx,
            centerY = y + footerHeightPx / 2f,
            inkMuted = inkMuted,
            attribution = if (metadata.isMapbox) MAPBOX_ATTRIBUTION else labels.vectorAttribution,
        )

        return output
    }

    private fun drawYearLegend(
        canvas: Canvas,
        years: List<Int>,
        allYears: List<Int>,
        selectedYear: Int?,
        startX: Float,
        centerY: Float,
        inkColor: Int,
        inkMuted: Int,
    ) {
        val dotRadius = dp(3f)
        val dotTextGap = dp(4f)
        val itemGap = dp(10f)
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = dp(10f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val textBaselineOffset = -(textPaint.ascent() + textPaint.descent()) / 2f
        val dimmedMuted = applyAlpha(inkMuted, 0.45f)

        var x = startX
        for (yr in years) {
            val isHighlighted = selectedYear == null || selectedYear == yr
            dotPaint.color = colorForYear(yr, allYears).toArgb()
            canvas.drawCircle(x + dotRadius, centerY, dotRadius, dotPaint)
            x += dotRadius * 2f + dotTextGap

            textPaint.color = if (isHighlighted) inkColor else dimmedMuted
            val label = yr.toString()
            canvas.drawText(label, x, centerY + textBaselineOffset, textPaint)
            x += textPaint.measureText(label) + itemGap
        }
    }

    private fun drawFooter(
        canvas: Canvas,
        startX: Float,
        endX: Float,
        centerY: Float,
        inkMuted: Int,
        attribution: String,
    ) {
        val iconSize = dp(14f)
        drawBrandMark(canvas, startX + iconSize / 2f, centerY, iconSize / 2f, inkMuted)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkMuted
            textSize = dp(11f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val brandBaseline = centerY - (brandPaint.ascent() + brandPaint.descent()) / 2f
        canvas.drawText("OurTrips", startX + iconSize + dp(5f), brandBaseline, brandPaint)

        val attrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = applyAlpha(inkMuted, 0.8f)
            textSize = dp(10f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        val attrBaseline = centerY - (attrPaint.ascent() + attrPaint.descent()) / 2f
        canvas.drawText(attribution, endX, attrBaseline, attrPaint)
    }

    /** 简约单色指南针/足迹品牌徽标（对齐 iOS `BrandIconView(style: .monochrome)`）。 */
    internal fun drawBrandMark(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int) {
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.color = color
            strokeWidth = radius * 0.24f
        }
        canvas.drawCircle(cx, cy, radius * 0.86f, stroke)

        val diamond = Path().apply {
            moveTo(cx, cy - radius * 0.52f)
            lineTo(cx + radius * 0.26f, cy)
            lineTo(cx, cy + radius * 0.52f)
            lineTo(cx - radius * 0.26f, cy)
            close()
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = color
        }
        canvas.drawPath(diamond, fill)
    }

    private fun buildStaticLayout(text: String, paint: TextPaint, widthPx: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, widthPx.coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .build()

    private fun centerCropRect(srcWidth: Int, srcHeight: Int, dstWidth: Float, dstHeight: Float): Rect {
        val srcAspect = srcWidth.toFloat() / max(1, srcHeight).toFloat()
        val dstAspect = dstWidth / max(1f, dstHeight)
        return if (srcAspect > dstAspect) {
            val cropWidth = (srcHeight * dstAspect).roundToInt().coerceIn(1, srcWidth)
            val left = (srcWidth - cropWidth) / 2
            Rect(left, 0, left + cropWidth, srcHeight)
        } else {
            val cropHeight = (srcWidth / dstAspect).roundToInt().coerceIn(1, srcHeight)
            val top = (srcHeight - cropHeight) / 2
            Rect(0, top, srcWidth, top + cropHeight)
        }
    }

    private fun applyAlpha(argb: Int, alphaFraction: Float): Int {
        val alpha = ((argb ushr 24) * alphaFraction).roundToInt().coerceIn(0, 255)
        return (alpha shl 24) or (argb and 0x00FFFFFF)
    }
}
