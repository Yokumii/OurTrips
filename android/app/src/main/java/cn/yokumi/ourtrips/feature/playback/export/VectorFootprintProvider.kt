package cn.yokumi.ourtrips.feature.playback.export

import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import cn.yokumi.ourtrips.core.geo.CityBoundary
import cn.yokumi.ourtrips.core.geo.FogOfWar
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Tier 3 离线矢量足迹底图提供者：
 * 无 Mapbox Token 或断网时启用，绘制支持 3D 透视收敛的暖纸/炭墨经纬网与城市足迹迷雾多边形。
 */
internal class VectorFootprintProvider(
    private val cities: List<CityBoundary>,
    private val fogWeights: Map<String, Int>,
    private val showFog: Boolean,
    private val isDark: Boolean,
    private val accentColorArgb: Int,
    private val canvasSize: CanvasSize,
) : BasemapFrameProvider {

    override val tier: BasemapTier = BasemapTier.VECTOR_FOOTPRINT

    private val maxFogWeight: Int = fogWeights.values.maxOrNull()?.coerceAtLeast(1) ?: 1

    private val bgColor: Int = if (isDark) AndroidColor.rgb(17, 17, 16) else AndroidColor.rgb(253, 253, 252)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f
        color = if (isDark) AndroidColor.argb(90, 54, 54, 50) else AndroidColor.argb(166, 230, 230, 226)
    }
    private val unvisitedFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = if (isDark) AndroidColor.argb(115, 36, 36, 34) else AndroidColor.argb(150, 240, 240, 236)
    }
    private val litFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.0f
        color = if (isDark) AndroidColor.argb(130, 66, 66, 60) else AndroidColor.argb(145, 214, 214, 208)
    }
    private val reusablePath = Path()

    override suspend fun prepare(initialCamera: VideoCamera): Boolean = true

    override fun drawBackdrop(canvas: Canvas, camera: VideoCamera) {
        canvas.drawColor(bgColor)
        drawGraticule(canvas, camera)
        if (cities.isNotEmpty()) {
            drawCityPolygons(canvas, camera)
        }
    }

    private fun drawGraticule(canvas: Canvas, camera: VideoCamera) {
        val step = when {
            camera.zoom > 6.5 -> 2.0
            camera.zoom > 4.5 -> 5.0
            else -> 10.0
        }
        val center = camera.coordinate
        val scale = 2.0.pow(max(0.0, camera.zoom - 2.0))
        val latSpan = (170.0 / scale).coerceIn(6.0, 80.0)
        val lngSpan = (260.0 / scale).coerceIn(8.0, 180.0)

        val minLatLine = max(-70.0, floor((center.latitude - latSpan) / step) * step)
        val maxLatLine = min(80.0, ceil((center.latitude + latSpan) / step) * step)
        val minLngLine = max(-180.0, floor((center.longitude - lngSpan) / step) * step)
        val maxLngLine = min(180.0, ceil((center.longitude + lngSpan) / step) * step)

        val latSubStep = max(0.5, (maxLatLine - minLatLine) / 16.0)
        var lng = minLngLine
        while (lng <= maxLngLine + 1e-3) {
            reusablePath.reset()
            var started = false
            var lat = minLatLine
            while (lat <= maxLatLine + 1e-3) {
                val pt = camera.projectWithClip(min(lat, maxLatLine), lng, canvasSize)
                if (pt != null) {
                    if (!started) {
                        reusablePath.moveTo(pt.x.toFloat(), pt.y.toFloat())
                        started = true
                    } else {
                        reusablePath.lineTo(pt.x.toFloat(), pt.y.toFloat())
                    }
                } else {
                    started = false
                }
                lat += latSubStep
            }
            if (!reusablePath.isEmpty) {
                canvas.drawPath(reusablePath, gridPaint)
            }
            lng += step
        }

        val lngSubStep = max(0.5, (maxLngLine - minLngLine) / 16.0)
        var lat = minLatLine
        while (lat <= maxLatLine + 1e-3) {
            reusablePath.reset()
            var started = false
            var curLng = minLngLine
            while (curLng <= maxLngLine + 1e-3) {
                val pt = camera.projectWithClip(lat, min(curLng, maxLngLine), canvasSize)
                if (pt != null) {
                    if (!started) {
                        reusablePath.moveTo(pt.x.toFloat(), pt.y.toFloat())
                        started = true
                    } else {
                        reusablePath.lineTo(pt.x.toFloat(), pt.y.toFloat())
                    }
                } else {
                    started = false
                }
                curLng += lngSubStep
            }
            if (!reusablePath.isEmpty) {
                canvas.drawPath(reusablePath, gridPaint)
            }
            lat += step
        }
    }

    private fun drawCityPolygons(canvas: Canvas, camera: VideoCamera) {
        val center = camera.coordinate
        val scale = 2.0.pow(max(0.0, camera.zoom - 2.0))
        val latSpan = (150.0 / scale).coerceIn(4.0, 70.0)
        val lngSpan = (220.0 / scale).coerceIn(6.0, 140.0)
        val viewMinLat = center.latitude - latSpan
        val viewMaxLat = center.latitude + latSpan
        val viewMinLng = center.longitude - lngSpan
        val viewMaxLng = center.longitude + lngSpan

        val accentR = AndroidColor.red(accentColorArgb)
        val accentG = AndroidColor.green(accentColorArgb)
        val accentB = AndroidColor.blue(accentColorArgb)

        for (city in cities) {
            if (city.east < viewMinLng || city.west > viewMaxLng ||
                city.north < viewMinLat || city.south > viewMaxLat
            ) {
                continue
            }

            val weight = fogWeights[city.id] ?: 0
            val fillPaint = if (weight > 0) {
                val intensity = FogOfWar.fogIntensity(weight = weight, maxWeight = maxFogWeight)
                val alpha = (intensity * if (isDark) 0.55 else 0.42).coerceIn(0.08, 0.72)
                litFillPaint.color = AndroidColor.argb((alpha * 255.0).roundToInt(), accentR, accentG, accentB)
                litFillPaint
            } else if (showFog) {
                unvisitedFillPaint
            } else {
                null
            }

            reusablePath.reset()
            for (polygon in city.polygons) {
                val outerRing = polygon.firstOrNull() ?: continue
                if (outerRing.size < 3) continue
                var started = false
                for ((ringLng, ringLat) in outerRing) {
                    val pt = camera.projectWithClip(ringLat, ringLng, canvasSize)
                    if (pt != null) {
                        if (!started) {
                            reusablePath.moveTo(pt.x.toFloat(), pt.y.toFloat())
                            started = true
                        } else {
                            reusablePath.lineTo(pt.x.toFloat(), pt.y.toFloat())
                        }
                    }
                }
                if (started) {
                    reusablePath.close()
                }
            }

            if (!reusablePath.isEmpty) {
                if (fillPaint != null) {
                    canvas.drawPath(reusablePath, fillPaint)
                }
                canvas.drawPath(reusablePath, borderPaint)
            }
        }
    }

    override fun cancel() = Unit

    override fun release() = Unit
}
