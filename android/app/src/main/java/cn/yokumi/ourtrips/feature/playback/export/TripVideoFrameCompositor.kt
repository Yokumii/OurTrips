package cn.yokumi.ourtrips.feature.playback.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.withClip
import androidx.core.graphics.withSave
import cn.yokumi.ourtrips.core.designsystem.BrandMarkCanvas
import cn.yokumi.ourtrips.core.designsystem.YearPaletteDefaultColor
import cn.yokumi.ourtrips.core.designsystem.parseHexColor
import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.feature.playback.PlaybackClock
import cn.yokumi.ourtrips.feature.playback.PlaybackSlide
import cn.yokumi.ourtrips.feature.playback.PlaybackStop
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 纯后台 6 层 Canvas 视频帧合成器（对齐 DESIGN.md 暖纸编辑风与 [cn.yokumi.ourtrips.feature.review.ReviewLongImageRenderer]）：
 * 1. 底图（Tier 1 3D Snapshotter 位图或 Tier 2/3 兜底绘制）+ 柔和调和层 + 3D 地平线大气渐变；
 * 2. 规划虚线、已行进实线、三态站点圆点、交通方式车头徽标与当前地名胶囊；
 * 3. 顶部与底部阅读对比度渐变衬底；
 * 4. 顶部滚动大字时钟 + 右侧空间品牌胶囊；
 * 5. Story 卡片（开篇扇形封面卡 / 交替微倾拍立得站点卡 / 回顾总结统计卡）；
 * 6. 底部 Story 分段进度条。
 */
internal class TripVideoFrameCompositor(
    private val plan: TripVideoPlan,
    private val config: TripVideoExportConfig,
    private val isDark: Boolean,
    private val safeRect: CanvasRect,
    private val assets: TripVideoExportAssets,
    private val labels: TripVideoRenderLabels,
    private val basemapTier: BasemapTier = BasemapTier.VECTOR_FOOTPRINT,
) {
    private val width: Float = config.aspectRatio.width.toFloat()
    private val height: Float = config.aspectRatio.height.toFloat()
    private val canvasSize: CanvasSize = CanvasSize(width.toDouble(), height.toDouble())
    private val isPortrait: Boolean = config.aspectRatio.isPortrait

    // 暖纸 / 炭墨编辑风自适应色板（与 DESIGN.md 及 Theme.kt 对齐）
    private val bgColor: Int = if (isDark) AndroidColor.rgb(17, 17, 16) else AndroidColor.rgb(253, 253, 252)
    private val surfaceColor: Int = if (isDark) AndroidColor.rgb(26, 26, 24) else AndroidColor.WHITE
    private val inlineFillColor: Int = if (isDark) AndroidColor.rgb(36, 36, 34) else AndroidColor.rgb(247, 247, 245)
    private val borderColor: Int = if (isDark) AndroidColor.rgb(54, 54, 50) else AndroidColor.rgb(230, 230, 226)
    private val inkColor: Int = if (isDark) AndroidColor.rgb(242, 242, 239) else AndroidColor.rgb(33, 32, 28)
    private val inkSecondaryColor: Int = if (isDark) AndroidColor.rgb(184, 182, 176) else AndroidColor.rgb(99, 99, 94)
    private val inkTertiaryColor: Int = if (isDark) AndroidColor.rgb(145, 143, 136) else AndroidColor.rgb(131, 130, 122)
    private val accentColor: Int = parseHexColor(plan.tripColorHex, fallback = YearPaletteDefaultColor).toArgb()

    private val fullRectF = RectF(0f, 0f, width, height)
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val reusablePath = Path()
    private val tempRectF = RectF()
    private val tempSrcRect = Rect()

    private val topScrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        val r = AndroidColor.red(bgColor)
        val g = AndroidColor.green(bgColor)
        val b = AndroidColor.blue(bgColor)
        shader = LinearGradient(
            0f,
            0f,
            0f,
            if (isPortrait) 340f else 240f,
            intArrayOf(
                AndroidColor.argb(224, r, g, b),
                AndroidColor.argb(95, r, g, b),
                AndroidColor.argb(0, r, g, b),
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    private val bottomScrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        val r = AndroidColor.red(bgColor)
        val g = AndroidColor.green(bgColor)
        val b = AndroidColor.blue(bgColor)
        val scrimH = if (isPortrait) 440f else 220f
        shader = LinearGradient(
            0f,
            height - scrimH,
            0f,
            height,
            intArrayOf(
                AndroidColor.argb(0, r, g, b),
                AndroidColor.argb(188, r, g, b),
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    /** 将 [prepared] 绘制到目标 [canvas] 上。 */
    fun drawFrame(
        canvas: Canvas,
        prepared: PreparedVideoFrame,
        externalMap: ExternalMapFrame?,
        fallbackBackdrop: BasemapFrameProvider?,
    ) {
        // 1. 地图底图
        drawBackdropLayer(canvas, prepared.camera, externalMap, fallbackBackdrop)

        // 2. 动态路线、站点圆点、交通车头徽标与当前地名胶囊
        drawRouteAndStopsLayer(canvas, prepared.camera, prepared.state, externalMap)

        // 3. 顶部与底部柔和衬底渐变
        canvas.drawRect(0f, 0f, width, if (isPortrait) 340f else 240f, topScrimPaint)
        val bottomH = if (isPortrait) 440f else 220f
        canvas.drawRect(0f, height - bottomH, width, height, bottomScrimPaint)

        // 4. 顶部滚动时钟与空间品牌胶囊
        drawTopHeader(canvas, prepared.state.clock)

        // 5. Story 卡片
        val segment = prepared.segment
        val elapsed = prepared.elapsedSec
        when (val slide = segment.slide) {
            PlaybackSlide.Intro -> {
                val appear = easeOutCubic(min(1.0, elapsed / 0.55)).toFloat()
                drawIntroCard(canvas, appear)
            }

            is PlaybackSlide.Stop -> {
                val stop = plan.stops.getOrNull(slide.stopIndex)
                if (stop != null) {
                    val cardStart = max(0.0, segment.arrivalDelaySec - 0.35)
                    val cardElapsed = elapsed - cardStart
                    if (cardElapsed > 0.0) {
                        val appear = easeOutCubic(min(1.0, cardElapsed / 0.42)).toFloat()
                        drawStopPolaroidCard(
                            canvas = canvas,
                            stop = stop,
                            stopIndex = slide.stopIndex,
                            photoIndex = prepared.state.photoIndex,
                            photoCrossfade = prepared.state.photoCrossfade,
                            appear = appear,
                        )
                    }
                }
            }

            PlaybackSlide.Summary -> {
                val appear = easeOutCubic(min(1.0, elapsed / 0.55)).toFloat()
                drawSummaryCard(canvas, appear)
            }

            is PlaybackSlide.Day -> Unit
        }

        // 6. 底部 Story 分段进度条与 Mapbox 归属水印
        val segFrac = (elapsed / max(0.01, segment.durationSec)).coerceIn(0.0, 1.0).toFloat()
        drawSegmentedProgressBar(
            canvas = canvas,
            activeSegmentIndex = prepared.segmentIndex,
            segmentFraction = segFrac,
        )
        if (shouldShowMapboxAttribution(basemapTier)) {
            drawMapboxAttribution(canvas)
        }
    }

    private fun drawBackdropLayer(
        canvas: Canvas,
        camera: VideoCamera,
        externalMap: ExternalMapFrame?,
        fallbackBackdrop: BasemapFrameProvider?,
    ) {
        if (externalMap != null && !externalMap.mapBitmap.isRecycled) {
            canvas.drawColor(bgColor)
            canvas.drawBitmap(externalMap.mapBitmap, null, fullRectF, bitmapPaint)
            val washAlpha = if (isDark) 20 else 15
            val washBase = if (isDark) AndroidColor.BLACK else bgColor
            canvas.drawColor(withAlpha(washBase, washAlpha))
        } else if (fallbackBackdrop != null) {
            fallbackBackdrop.drawBackdrop(canvas, camera)
            if (camera.pitch > 10.0) {
                val share = ((camera.pitch - 10.0) / 44.0).coerceIn(0.0, 1.0)
                val horizonAlpha = ((if (isDark) 0.45 else 0.55) * share * 255.0).roundToInt()
                val horizonColor = if (isDark) {
                    AndroidColor.argb(horizonAlpha, 28, 30, 34)
                } else {
                    AndroidColor.argb(horizonAlpha, 244, 246, 248)
                }
                val horizonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f,
                        0f,
                        0f,
                        height * 0.28f,
                        horizonColor,
                        withAlpha(horizonColor, 0),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, width, height * 0.28f, horizonPaint)
            }
        } else {
            canvas.drawColor(bgColor)
        }
    }

    private fun drawRouteAndStopsLayer(
        canvas: Canvas,
        camera: VideoCamera,
        state: EvaluatedFrameState,
        externalMap: ExternalMapFrame?,
    ) {
        val plannedPts = externalMap?.plannedRoute
            ?: plan.plannedRoute.map { camera.projectWithClip(it.latitude, it.longitude, canvasSize) }
        val drawnPts = externalMap?.drawnRoute
            ?: state.drawnRoute.map { camera.projectWithClip(it.latitude, it.longitude, canvasSize) }

        // 规划虚线
        if (plannedPts.size >= 2) {
            strokePaint.apply {
                color = withAlpha(accentColor, if (isDark) 96 else 78)
                strokeWidth = 6f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                pathEffect = DashPathEffect(floatArrayOf(16f, 14f), 0f)
            }
            drawProjectedPolyline(canvas, plannedPts, strokePaint)
            strokePaint.pathEffect = null
        }

        // 已行进实线（外描边 + 主题色实线）
        if (drawnPts.size >= 2) {
            strokePaint.apply {
                color = if (isDark) AndroidColor.argb(180, 17, 17, 16) else AndroidColor.argb(215, 255, 255, 255)
                strokeWidth = 14f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                pathEffect = null
            }
            drawProjectedPolyline(canvas, drawnPts, strokePaint)

            strokePaint.apply {
                color = accentColor
                strokeWidth = 8.5f
            }
            drawProjectedPolyline(canvas, drawnPts, strokePaint)
        }

        // 站点圆点（未到 / 已到 / 当前）
        for (stop in plan.stops) {
            val pt = externalMap?.stopPoints?.get(stop.stopIndex)
                ?: stop.coordinate?.let { camera.projectWithClip(it.latitude, it.longitude, canvasSize) }
                ?: continue
            val isActive = state.activeStopIndex == stop.stopIndex
            val isVisited = stop.stopIndex <= state.drawnStopIndex
            val radius = when {
                isActive -> 12f
                isVisited -> 8.5f
                else -> 6.5f
            }
            fillPaint.color = surfaceColor
            canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), radius + 3.5f, fillPaint)
            fillPaint.color = when {
                isActive -> accentColor
                isVisited -> accentColor
                else -> inkTertiaryColor
            }
            canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), radius, fillPaint)
        }

        // 交通方式车头徽标
        val tipPt = externalMap?.activeTip
            ?: state.activeTip?.let { camera.projectWithClip(it.latitude, it.longitude, canvasSize) }
        if (tipPt != null) {
            drawVehicleBadge(canvas, tipPt.x.toFloat(), tipPt.y.toFloat(), state.activeMode)
        }

        // 当前站点名称胶囊
        val labelInfo = state.activePlaceLabel
        if (labelInfo != null) {
            val labelPt = externalMap?.activePlaceLabel
                ?: camera.projectWithClip(labelInfo.first.latitude, labelInfo.first.longitude, canvasSize)
            if (labelPt != null) {
                drawPlaceLabelPill(canvas, labelPt.x.toFloat(), labelPt.y.toFloat() - 44f, labelInfo.second)
            }
        }
    }

    private fun drawProjectedPolyline(canvas: Canvas, points: List<CanvasPoint?>, paint: Paint) {
        reusablePath.reset()
        var started = false
        for (pt in points) {
            if (pt == null) {
                started = false
                continue
            }
            if (!started) {
                reusablePath.moveTo(pt.x.toFloat(), pt.y.toFloat())
                started = true
            } else {
                reusablePath.lineTo(pt.x.toFloat(), pt.y.toFloat())
            }
        }
        if (!reusablePath.isEmpty) {
            canvas.drawPath(reusablePath, paint)
        }
    }

    private fun drawVehicleBadge(canvas: Canvas, cx: Float, cy: Float, mode: RouteMode) {
        val radius = 24f
        fillPaint.color = withAlpha(AndroidColor.BLACK, 60)
        canvas.drawCircle(cx, cy + 4f, radius + 2f, fillPaint)
        fillPaint.color = AndroidColor.WHITE
        canvas.drawCircle(cx, cy, radius + 3.5f, fillPaint)
        fillPaint.color = accentColor
        canvas.drawCircle(cx, cy, radius, fillPaint)

        // 居中绘制简洁矢量交通图标
        val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            style = Paint.Style.FILL
        }
        val glyphStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 2.6f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.withSave {
            translate(cx, cy)
            when (mode) {
                RouteMode.PLANE -> {
                    reusablePath.reset()
                    reusablePath.moveTo(0f, -12f)
                    reusablePath.lineTo(3.5f, -3f)
                    reusablePath.lineTo(12f, 2f)
                    reusablePath.lineTo(12f, 5f)
                    reusablePath.lineTo(3.5f, 3f)
                    reusablePath.lineTo(3.5f, 9f)
                    reusablePath.lineTo(7f, 11.5f)
                    reusablePath.lineTo(7f, 13.5f)
                    reusablePath.lineTo(0f, 11.5f)
                    reusablePath.lineTo(-7f, 13.5f)
                    reusablePath.lineTo(-7f, 11.5f)
                    reusablePath.lineTo(-3.5f, 9f)
                    reusablePath.lineTo(-3.5f, 3f)
                    reusablePath.lineTo(-12f, 5f)
                    reusablePath.lineTo(-12f, 2f)
                    reusablePath.lineTo(-3.5f, -3f)
                    reusablePath.close()
                    drawPath(reusablePath, glyphPaint)
                }

                RouteMode.TRAIN -> {
                    tempRectF.set(-8f, -10f, 8f, 6f)
                    drawRoundRect(tempRectF, 3.5f, 3.5f, glyphStroke)
                    drawLine(-8f, -2f, 8f, -2f, glyphStroke)
                    drawCircle(-4f, 2.5f, 1.6f, glyphPaint)
                    drawCircle(4f, 2.5f, 1.6f, glyphPaint)
                    drawLine(-6f, 9.5f, -3f, 6.5f, glyphStroke)
                    drawLine(6f, 9.5f, 3f, 6.5f, glyphStroke)
                }

                RouteMode.FERRY -> {
                    reusablePath.reset()
                    reusablePath.moveTo(-11f, 2f)
                    reusablePath.lineTo(11f, 2f)
                    reusablePath.lineTo(8f, 9f)
                    reusablePath.lineTo(-8f, 9f)
                    reusablePath.close()
                    drawPath(reusablePath, glyphPaint)
                    tempRectF.set(-6f, -7f, 6f, 1f)
                    drawRoundRect(tempRectF, 2f, 2f, glyphStroke)
                }

                RouteMode.CAR -> {
                    reusablePath.reset()
                    reusablePath.moveTo(-10f, 1f)
                    reusablePath.lineTo(-7f, -7f)
                    reusablePath.lineTo(7f, -7f)
                    reusablePath.lineTo(10f, 1f)
                    reusablePath.lineTo(10f, 7f)
                    reusablePath.lineTo(-10f, 7f)
                    reusablePath.close()
                    drawPath(reusablePath, glyphStroke)
                    drawCircle(-6f, 7f, 2.4f, glyphPaint)
                    drawCircle(6f, 7f, 2.4f, glyphPaint)
                }
            }
        }
    }

    private fun drawPlaceLabelPill(canvas: Canvas, cx: Float, cy: Float, text: String) {
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val maxTextW = 360f
        val ellipsized = TextUtils.ellipsize(text, textPaint, maxTextW, TextUtils.TruncateAt.END).toString()
        val tw = textPaint.measureText(ellipsized)
        val padX = 20f
        val pillW = tw + padX * 2f
        val pillH = 48f
        val left = (cx - pillW / 2f).coerceIn(safeRect.left.toFloat(), safeRect.right.toFloat() - pillW)
        val top = (cy - pillH).coerceIn(safeRect.top.toFloat() + 100f, safeRect.bottom.toFloat() - pillH)

        tempRectF.set(left, top, left + pillW, top + pillH)
        fillPaint.color = withAlpha(surfaceColor, 238)
        canvas.drawRoundRect(tempRectF, pillH / 2f, pillH / 2f, fillPaint)
        strokePaint.apply {
            color = borderColor
            strokeWidth = 2f
            pathEffect = null
        }
        canvas.drawRoundRect(tempRectF, pillH / 2f, pillH / 2f, strokePaint)
        canvas.drawText(ellipsized, left + padX, baselineForCenter(top + pillH / 2f, textPaint), textPaint)
    }

    private fun drawTopHeader(canvas: Canvas, clock: PlaybackClock) {
        val left = safeRect.left.toFloat()
        val top = safeRect.top.toFloat()
        val right = safeRect.right.toFloat()

        // 右侧空间品牌胶囊
        val brandTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val maxBrandTextW = 260f
        val brandName = TextUtils.ellipsize(
            plan.spaceName,
            brandTextPaint,
            maxBrandTextW,
            TextUtils.TruncateAt.END,
        ).toString()
        val brandTextW = brandTextPaint.measureText(brandName)
        val iconSize = 28f
        val pillPadX = 18f
        val pillH = 54f
        val pillW = pillPadX * 2f + iconSize + 10f + brandTextW
        val pillLeft = right - pillW
        tempRectF.set(pillLeft, top, right, top + pillH)
        fillPaint.color = withAlpha(surfaceColor, 224)
        canvas.drawRoundRect(tempRectF, pillH / 2f, pillH / 2f, fillPaint)
        strokePaint.apply {
            color = withAlpha(borderColor, 210)
            strokeWidth = 2f
            pathEffect = null
        }
        canvas.drawRoundRect(tempRectF, pillH / 2f, pillH / 2f, strokePaint)

        BrandMarkCanvas.drawMonochromeOrbit(
            canvas = canvas,
            cx = pillLeft + pillPadX + iconSize / 2f,
            cy = top + pillH / 2f,
            size = iconSize,
            color = inkColor,
        )
        canvas.drawText(
            brandName,
            pillLeft + pillPadX + iconSize + 10f,
            baselineForCenter(top + pillH / 2f, brandTextPaint),
            brandTextPaint,
        )

        // 左侧滚动时钟（第 N 天 + 日期时间）
        val maxClockW = (pillLeft - left - 20f).coerceAtLeast(180f)
        val dayPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkTertiaryColor
            textSize = 24f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.1f
            fontFeatureSettings = "tnum"
        }
        val clockPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            textSize = 40f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            fontFeatureSettings = "tnum"
        }
        val dayStr = labels.dayLabel(clock.day)
        val dateTimeStr = TextUtils.ellipsize(
            labels.formatClockDateTime(clock),
            clockPaint,
            maxClockW,
            TextUtils.TruncateAt.END,
        ).toString()

        canvas.drawText(dayStr, left, top + 24f, dayPaint)
        canvas.drawText(dateTimeStr, left, top + 72f, clockPaint)
    }

    private fun drawIntroCard(canvas: Canvas, appear: Float) {
        val cardW = if (isPortrait) min(safeRect.width.toFloat(), 760f) else min(safeRect.width.toFloat() * 0.52f, 820f)
        val padX = 48f
        val padY = 48f
        val contentW = (cardW - padX * 2f).roundToInt().coerceAtLeast(200)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            textSize = 52f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titleLayout = buildStaticLayout(plan.trip.title, titlePaint, contentW, Layout.Alignment.ALIGN_CENTER, 2)

        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkSecondaryColor
            textSize = 26f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            fontFeatureSettings = "tnum"
        }
        val metaText = labels.introMeta(plan.dateRangeText, plan.trip.dayCount, plan.stops.size)
        val metaLayout = buildStaticLayout(metaText, metaPaint, contentW, Layout.Alignment.ALIGN_CENTER, 2)

        val coverBitmaps = plan.covers.take(3).mapNotNull { assets.mediaBitmaps[it.id] }
        val coverBlockH = if (coverBitmaps.isNotEmpty()) 196f else 0f
        val cardH = padY * 2f + titleLayout.height + 20f + metaLayout.height +
            (if (coverBlockH > 0f) 34f + coverBlockH else 0f)

        val cx = safeRect.midX.toFloat()
        val cy = safeRect.midY.toFloat() + (1f - appear) * 44f
        val left = cx - cardW / 2f
        val top = cy - cardH / 2f

        canvas.withSave {
            val saveAlpha = (appear * 255f).roundToInt().coerceIn(0, 255)
            saveLayerAlpha(left - 24f, top - 24f, left + cardW + 24f, top + cardH + 40f, saveAlpha)

            drawCardSurface(canvas, RectF(left, top, left + cardW, top + cardH), cornerRadius = 44f)

            var y = top + padY
            withSave {
                translate(left + padX, y)
                titleLayout.draw(this)
            }
            y += titleLayout.height + 20f
            withSave {
                translate(left + padX, y)
                metaLayout.draw(this)
            }
            y += metaLayout.height

            if (coverBitmaps.isNotEmpty()) {
                y += 34f
                val thumbSize = 168f
                val overlap = 26f
                val totalRowW = coverBitmaps.size * thumbSize - (coverBitmaps.size - 1) * overlap
                val startX = cx - totalRowW / 2f
                val centerY = y + thumbSize / 2f + 10f
                val order = if (coverBitmaps.size == 3) listOf(0, 2, 1) else coverBitmaps.indices.toList()
                for (i in order) {
                    val bmp = coverBitmaps[i]
                    val angle = when (coverBitmaps.size) {
                        3 if i == 0 -> -6f
                        3 if i == 2 -> 6f
                        2 if i == 0 -> -4f
                        2 if i == 1 -> 4f
                        else -> 0f
                    }
                    val itemCx = startX + i * (thumbSize - overlap) + thumbSize / 2f
                    withSave {
                        translate(itemCx, centerY)
                        rotate(angle)
                        val frameRect = RectF(-thumbSize / 2f, -thumbSize / 2f, thumbSize / 2f, thumbSize / 2f)
                        drawCardSurface(canvas, frameRect, cornerRadius = 22f)
                        val inset = 8f
                        drawCenterCroppedBitmap(
                            canvas = canvas,
                            bitmap = bmp,
                            dst = RectF(
                                frameRect.left + inset,
                                frameRect.top + inset,
                                frameRect.right - inset,
                                frameRect.bottom - inset,
                            ),
                            cornerRadius = 16f,
                            alpha = 255,
                        )
                    }
                }
            }
        }
    }

    private fun drawStopPolaroidCard(
        canvas: Canvas,
        stop: PlaybackStop,
        stopIndex: Int,
        photoIndex: Int,
        photoCrossfade: Float,
        appear: Float,
    ) {
        val cardW = if (isPortrait) min(safeRect.width.toFloat(), 760f) else min(safeRect.width.toFloat() * 0.42f, 680f)
        val pad = 26f
        val innerW = cardW - pad * 2f
        val photoH = if (stop.images.isNotEmpty()) (if (isPortrait) 440f else 340f) else 0f

        val placeTitle = stop.shortPlaceName ?: labels.enRoute
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkSecondaryColor
            textSize = 27f
            typeface = Typeface.DEFAULT
        }
        val bodyLayout = if (stop.moment.text.isNotBlank()) {
            buildStaticLayout(
                stop.moment.text,
                bodyPaint,
                innerW.roundToInt().coerceAtLeast(160),
                Layout.Alignment.ALIGN_NORMAL,
                maxLines = 4,
            )
        } else {
            null
        }

        val headerRowH = 44f
        val cardH = pad * 2f +
            (if (photoH > 0f) photoH + 24f else 0f) +
            headerRowH +
            (if (bodyLayout != null) 14f + bodyLayout.height else 0f)

        val left = if (isPortrait) {
            safeRect.midX.toFloat() - cardW / 2f
        } else {
            safeRect.right.toFloat() - cardW
        }
        val bottomAnchor = safeRect.bottom.toFloat() - 36f
        val top = (bottomAnchor - cardH) + (1f - appear) * 48f
        val tilt = if (stopIndex % 2 == 0) -1.6f else 1.6f

        canvas.withSave {
            val saveAlpha = (appear * 255f).roundToInt().coerceIn(0, 255)
            saveLayerAlpha(left - 40f, top - 40f, left + cardW + 40f, top + cardH + 56f, saveAlpha)
            rotate(tilt, left + cardW / 2f, top + cardH / 2f)

            drawCardSurface(canvas, RectF(left, top, left + cardW, top + cardH), cornerRadius = 32f)

            var y = top + pad
            if (photoH > 0f) {
                val photoRect = RectF(left + pad, y, left + pad + innerW, y + photoH)
                fillPaint.color = inlineFillColor
                drawRoundRect(photoRect, 18f, 18f, fillPaint)

                val safeIdx = photoIndex.coerceIn(0, stop.images.lastIndex)
                val currBmp = assets.mediaBitmaps[stop.images[safeIdx].id]
                val prevBmp = if (safeIdx > 0 && photoCrossfade < 0.99f) {
                    assets.mediaBitmaps[stop.images[safeIdx - 1].id]
                } else {
                    null
                }
                if (prevBmp != null) {
                    drawCenterCroppedBitmap(canvas, prevBmp, photoRect, cornerRadius = 18f, alpha = 255)
                }
                if (currBmp != null) {
                    val alpha = if (prevBmp != null) (photoCrossfade * 255f).roundToInt().coerceIn(0, 255) else 255
                    drawCenterCroppedBitmap(canvas, currBmp, photoRect, cornerRadius = 18f, alpha = alpha)
                }
                y += photoH + 24f
            }

            // 地点行（主题圆点 + 地点名 + 图序）
            val rowMidY = y + headerRowH / 2f
            fillPaint.color = accentColor
            drawCircle(left + pad + 10f, rowMidY, 9f, fillPaint)

            var counterW = 0f
            if (stop.images.size > 1) {
                val counterPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = inkTertiaryColor
                    textSize = 24f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    fontFeatureSettings = "tnum"
                    textAlign = Paint.Align.RIGHT
                }
                val counterText = "${photoIndex.coerceIn(0, stop.images.lastIndex) + 1}/${stop.images.size}"
                counterW = counterPaint.measureText(counterText) + 16f
                drawText(counterText, left + pad + innerW, baselineForCenter(rowMidY, counterPaint), counterPaint)
            }

            val maxTitleW = (innerW - 30f - counterW).coerceAtLeast(100f)
            val ellipsizedTitle = TextUtils.ellipsize(placeTitle, titlePaint, maxTitleW, TextUtils.TruncateAt.END)
                .toString()
            drawText(ellipsizedTitle, left + pad + 28f, baselineForCenter(rowMidY, titlePaint), titlePaint)
            y += headerRowH

            if (bodyLayout != null) {
                y += 14f
                withSave {
                    translate(left + pad, y)
                    bodyLayout.draw(this)
                }
            }
        }
    }

    private fun drawSummaryCard(canvas: Canvas, appear: Float) {
        val cardW = if (isPortrait) min(safeRect.width.toFloat(), 780f) else min(safeRect.width.toFloat() * 0.56f, 880f)
        val padX = 44f
        val padY = 44f
        val innerW = cardW - padX * 2f

        val eyebrowPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            textSize = 48f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titleLayout = buildStaticLayout(
            plan.trip.title,
            titlePaint,
            innerW.roundToInt().coerceAtLeast(200),
            Layout.Alignment.ALIGN_CENTER,
            maxLines = 2,
        )
        val datePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkSecondaryColor
            textSize = 24f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            fontFeatureSettings = "tnum"
            textAlign = Paint.Align.CENTER
        }

        val stats = plan.summaryStats.take(6)
        val cols = if (isPortrait) 2 else 3
        val rows = (stats.size + cols - 1) / cols
        val cellH = 120f
        val cellGap = 18f
        val gridH = if (rows > 0) rows * cellH + (rows - 1) * cellGap else 0f

        val cardH = padY * 2f + 32f + 16f + titleLayout.height + 16f + 32f + (if (gridH > 0f) 32f + gridH else 0f)
        val cx = safeRect.midX.toFloat()
        val cy = safeRect.midY.toFloat() + (1f - appear) * 44f
        val left = cx - cardW / 2f
        val top = cy - cardH / 2f

        canvas.withSave {
            val saveAlpha = (appear * 255f).roundToInt().coerceIn(0, 255)
            saveLayerAlpha(left - 24f, top - 24f, left + cardW + 24f, top + cardH + 40f, saveAlpha)

            drawCardSurface(canvas, RectF(left, top, left + cardW, top + cardH), cornerRadius = 44f)

            var y = top + padY
            drawText(labels.summaryEyebrow, cx, y + 24f, eyebrowPaint)
            y += 48f
            withSave {
                translate(left + padX, y)
                titleLayout.draw(this)
            }
            y += titleLayout.height + 16f
            drawText(plan.dateRangeText, cx, y + 24f, datePaint)
            y += 64f

            if (stats.isNotEmpty()) {
                val cellW = (innerW - cellGap * (cols - 1)) / cols
                val valuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = inkColor
                    textSize = 42f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    fontFeatureSettings = "tnum"
                    textAlign = Paint.Align.CENTER
                }
                val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = inkSecondaryColor
                    textSize = 23f
                    typeface = Typeface.DEFAULT
                    textAlign = Paint.Align.CENTER
                }
                stats.forEachIndexed { idx, stat ->
                    val r = idx / cols
                    val c = idx % cols
                    val cellLeft = left + padX + c * (cellW + cellGap)
                    val cellTop = y + r * (cellH + cellGap)
                    tempRectF.set(cellLeft, cellTop, cellLeft + cellW, cellTop + cellH)
                    fillPaint.color = inlineFillColor
                    drawRoundRect(tempRectF, 22f, 22f, fillPaint)
                    val cellCx = cellLeft + cellW / 2f
                    drawText(stat.value, cellCx, cellTop + 58f, valuePaint)
                    drawText(labels.statLabel(stat.kind), cellCx, cellTop + 96f, labelPaint)
                }
            }
        }
    }

    private fun drawSegmentedProgressBar(canvas: Canvas, activeSegmentIndex: Int, segmentFraction: Float) {
        val count = plan.segments.size
        if (count <= 0) return

        val left = safeRect.left.toFloat()
        val barW = safeRect.width.toFloat()
        val barH = 7f
        val top = safeRect.bottom.toFloat() - barH
        val gap = if (count > 24) 4f else 8f
        val segW = ((barW - gap * (count - 1)) / count).coerceAtLeast(3f)
        val radius = barH / 2f

        for (i in 0 until count) {
            val x = left + i * (segW + gap)
            tempRectF.set(x, top, x + segW, top + barH)
            fillPaint.color = withAlpha(borderColor, 200)
            canvas.drawRoundRect(tempRectF, radius, radius, fillPaint)

            val fillFrac = when {
                i < activeSegmentIndex -> 1f
                i == activeSegmentIndex -> segmentFraction.coerceIn(0f, 1f)
                else -> 0f
            }
            if (fillFrac > 0.001f) {
                tempRectF.set(x, top, x + segW * fillFrac, top + barH)
                fillPaint.color = if (i == activeSegmentIndex) accentColor else inkColor
                canvas.drawRoundRect(tempRectF, radius, radius, fillPaint)
            }
        }
    }

    private fun drawMapboxAttribution(canvas: Canvas) {
        val attrPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(inkTertiaryColor, 200)
            textSize = 18f
            typeface = Typeface.DEFAULT
            textAlign = Paint.Align.RIGHT
        }
        val baseline = min(height - 16f, safeRect.bottom.toFloat() + 26f)
        canvas.drawText(MAPBOX_ATTRIBUTION, safeRect.right.toFloat(), baseline, attrPaint)
    }

    private fun drawCardSurface(canvas: Canvas, rect: RectF, cornerRadius: Float) {
        fillPaint.color = withAlpha(AndroidColor.BLACK, if (isDark) 82 else 28)
        tempRectF.set(rect.left, rect.top + 10f, rect.right, rect.bottom + 14f)
        canvas.drawRoundRect(tempRectF, cornerRadius, cornerRadius, fillPaint)

        fillPaint.color = withAlpha(surfaceColor, 244)
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, fillPaint)
        strokePaint.apply {
            color = borderColor
            strokeWidth = 2f
            pathEffect = null
        }
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, strokePaint)
    }

    private fun drawCenterCroppedBitmap(canvas: Canvas, bitmap: Bitmap, dst: RectF, cornerRadius: Float, alpha: Int) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
        val dstRatio = dst.width() / dst.height().coerceAtLeast(1f)
        val srcRatio = bitmap.width.toFloat() / bitmap.height.toFloat()
        if (srcRatio > dstRatio) {
            val cropW = (bitmap.height * dstRatio).roundToInt().coerceIn(1, bitmap.width)
            val left = (bitmap.width - cropW) / 2
            tempSrcRect.set(left, 0, left + cropW, bitmap.height)
        } else {
            val cropH = (bitmap.width / dstRatio).roundToInt().coerceIn(1, bitmap.height)
            val top = (bitmap.height - cropH) / 2
            tempSrcRect.set(0, top, bitmap.width, top + cropH)
        }

        reusablePath.reset()
        reusablePath.addRoundRect(dst, cornerRadius, cornerRadius, Path.Direction.CW)
        canvas.withClip(reusablePath) {
            bitmapPaint.alpha = alpha
            drawBitmap(bitmap, tempSrcRect, dst, bitmapPaint)
            bitmapPaint.alpha = 255
        }
    }

    private fun buildStaticLayout(
        text: String,
        paint: TextPaint,
        widthPx: Int,
        alignment: Layout.Alignment,
        maxLines: Int,
    ): StaticLayout = StaticLayout.Builder.obtain(text, 0, text.length, paint, widthPx)
        .setAlignment(alignment)
        .setLineSpacing(6f, 1.0f)
        .setIncludePad(false)
        .setMaxLines(maxLines)
        .setEllipsize(TextUtils.TruncateAt.END)
        .build()

    private fun baselineForCenter(centerY: Float, paint: Paint): Float {
        val fm = paint.fontMetrics
        return centerY - (fm.ascent + fm.descent) / 2f
    }

    private fun easeOutCubic(t: Double): Double {
        val clamped = t.coerceIn(0.0, 1.0)
        return 1.0 - (1.0 - clamped).pow(3.0)
    }

    private fun withAlpha(color: Int, alpha: Int): Int = AndroidColor.argb(
        alpha.coerceIn(0, 255),
        AndroidColor.red(color),
        AndroidColor.green(color),
        AndroidColor.blue(color),
    )

    companion object {
        const val MAPBOX_ATTRIBUTION: String = "© Mapbox © OpenStreetMap"

        fun shouldShowMapboxAttribution(tier: BasemapTier): Boolean = when (tier) {
            BasemapTier.MAPBOX_3D_SNAPSHOT,
            BasemapTier.MAPBOX_RASTER_TILES,
            -> true

            BasemapTier.VECTOR_FOOTPRINT -> false
        }
    }
}
