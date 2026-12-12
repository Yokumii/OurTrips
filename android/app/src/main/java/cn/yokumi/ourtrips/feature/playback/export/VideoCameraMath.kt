package cn.yokumi.ourtrips.feature.playback.export

import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.geo.LatLng
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.tan

/** 纯 Kotlin 画布尺寸（用于与 Android 图形类型解耦的 JVM 可测相机数学）。 */
data class CanvasSize(val width: Double, val height: Double) {
    fun fullRect(): CanvasRect = CanvasRect(left = 0.0, top = 0.0, width = width, height = height)
}

/** 纯 Kotlin 画布矩形区域。 */
data class CanvasRect(val left: Double, val top: Double, val width: Double, val height: Double) {
    val right: Double get() = left + width
    val bottom: Double get() = top + height
    val midX: Double get() = left + width / 2.0
    val midY: Double get() = top + height / 2.0
}

/** 纯 Kotlin 二维画布点。 */
data class CanvasPoint(val x: Double, val y: Double)

/** 透视投影结果（含是否在近平面之前可见的标记）。 */
data class ProjectedPoint(val point: CanvasPoint, val visible: Boolean)

/**
 * 3D 透视与墨卡托视频相机数学（对齐 Web `camera.ts` 与 iOS `VideoCamera`）：
 * - `(centerX, centerY)` 为归一化 Web Mercator 世界坐标 `[0, 1]`；
 * - `zoom` 为 Mapbox 像素空间缩放级别（世界宽 `512 * 2^zoom` px）；
 * - 支持 3D Flyover（54° 俯视 + 航向旋转）及帧间指数阻尼平滑插值。
 */
data class VideoCamera(
    val centerX: Double,
    val centerY: Double,
    val zoom: Double,
    val pitch: Double,
    val bearing: Double,
    val anchorX: Double,
    val anchorY: Double,
) {
    val coordinate: LatLng
        get() {
            val lng = (centerX * 360.0 - 180.0).coerceIn(-180.0, 180.0)
            val n = PI * (1.0 - 2.0 * centerY)
            val lat = (atan(sinh(n)) * 180.0 / PI).coerceIn(-85.0, 85.0)
            return LatLng(latitude = lat, longitude = lng)
        }

    /** 将已按相机航向旋转后的地面偏移 `(rx, ry)`（当前 `zoom` 像素单位）投影至画布坐标。 */
    fun projectRotatedOffset(rx: Double, ry: Double, canvasSize: CanvasSize): ProjectedPoint {
        val clampedPitch = pitch.coerceIn(0.0, MAX_PROJECT_PITCH)
        if (clampedPitch < 0.05) {
            return ProjectedPoint(
                point = CanvasPoint(x = anchorX + rx, y = anchorY + ry),
                visible = true,
            )
        }
        val pitchRad = clampedPitch * PI / 180.0
        val focal = max(canvasSize.width, canvasSize.height) * FOCAL_LENGTH_FACTOR
        val yTilt = ry * cos(pitchRad)
        val rawZ = focal - ry * sin(pitchRad)
        val visible = rawZ > focal * NEAR_PLANE_VISIBLE_RATIO
        val zCam = max(focal * NEAR_PLANE_CLAMP_RATIO, rawZ)
        val persp = focal / zCam
        return ProjectedPoint(
            point = CanvasPoint(x = anchorX + rx * persp, y = anchorY + yTilt * persp),
            visible = visible,
        )
    }

    /** 投影经纬度至画布坐标；若位于 3D 近平面之后或越界则返回 `null`。 */
    fun projectWithClip(lat: Double, lng: Double, canvasSize: CanvasSize): CanvasPoint? {
        val worldPixels = TILE_WORLD_BASE_PX * 2.0.pow(zoom)
        val dx = (mercatorX(lng) - centerX) * worldPixels
        val dy = (mercatorY(lat) - centerY) * worldPixels

        val rx: Double
        val ry: Double
        if (abs(bearing) < 0.01) {
            rx = dx
            ry = dy
        } else {
            val bRad = bearing * PI / 180.0
            val cosB = cos(bRad)
            val sinB = sin(bRad)
            rx = dx * cosB + dy * sinB
            ry = -dx * sinB + dy * cosB
        }

        val projected = projectRotatedOffset(rx = rx, ry = ry, canvasSize = canvasSize)
        val pt = projected.point
        if (!projected.visible || !pt.x.isFinite() || !pt.y.isFinite() ||
            abs(pt.x) >= MAX_SCREEN_COORD || abs(pt.y) >= MAX_SCREEN_COORD
        ) {
            return null
        }
        return pt
    }

    /** 以指数阻尼平滑趋近目标相机，按最短角差旋转航向。 */
    fun stepTowards(target: VideoCamera, dtSec: Double): VideoCamera {
        val dt = dtSec.coerceAtLeast(0.0)
        val alphaPos = 1.0 - exp(-dt * POSITION_DAMPING)
        val alphaPitch = 1.0 - exp(-dt * PITCH_DAMPING)
        val alphaBearing = 1.0 - exp(-dt * BEARING_DAMPING)
        val dBearing = shortestAngleDelta(from = bearing, to = target.bearing)
        return VideoCamera(
            centerX = centerX + (target.centerX - centerX) * alphaPos,
            centerY = centerY + (target.centerY - centerY) * alphaPos,
            zoom = zoom + (target.zoom - zoom) * alphaPos,
            pitch = pitch + (target.pitch - pitch) * alphaPitch,
            bearing = normalizeBearing(bearing + dBearing * alphaBearing),
            anchorX = anchorX + (target.anchorX - anchorX) * alphaPos,
            anchorY = anchorY + (target.anchorY - anchorY) * alphaPos,
        )
    }

    companion object {
        const val FLYOVER_PITCH: Double = 54.0
        const val FLYOVER_ZOOM_IN: Double = 0.5
        const val FLYOVER_MAX_ZOOM: Double = 12.0
        private const val TILE_WORLD_BASE_PX: Double = 512.0
        private const val MAX_MERCATOR_LAT: Double = 85.051129
        private const val MAX_PROJECT_PITCH: Double = 62.0
        private const val FOCAL_LENGTH_FACTOR: Double = 1.35
        private const val NEAR_PLANE_VISIBLE_RATIO: Double = 0.14
        private const val NEAR_PLANE_CLAMP_RATIO: Double = 0.16
        private const val MAX_SCREEN_COORD: Double = 14_000.0
        private const val POSITION_DAMPING: Double = 4.2
        private const val PITCH_DAMPING: Double = 3.5
        private const val BEARING_DAMPING: Double = 2.4

        fun mercatorX(lng: Double): Double = (lng + 180.0) / 360.0

        fun mercatorY(lat: Double): Double {
            val clamped = lat.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT)
            val rad = clamped * PI / 180.0
            return (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0
        }

        fun normalizeBearing(deg: Double): Double {
            val m = deg % 360.0
            return if (m < 0.0) m + 360.0 else m
        }

        fun shortestAngleDelta(from: Double, to: Double): Double {
            var delta = (to - from) % 360.0
            if (delta > 180.0) delta -= 360.0
            if (delta < -180.0) delta += 360.0
            return delta
        }

        /** 计算覆盖整条旅程的全览相机。 */
        fun overview(points: List<LatLng>, mapRect: CanvasRect): VideoCamera {
            val ax = mapRect.midX
            val ay = mapRect.midY
            val first = points.firstOrNull() ?: return VideoCamera(
                centerX = mercatorX(105.0),
                centerY = mercatorY(35.0),
                zoom = 3.4,
                pitch = 0.0,
                bearing = 0.0,
                anchorX = ax,
                anchorY = ay,
            )

            var minX = mercatorX(first.longitude)
            var maxX = minX
            var minY = mercatorY(first.latitude)
            var maxY = minY
            for (i in 1 until points.size) {
                val x = mercatorX(points[i].longitude)
                val y = mercatorY(points[i].latitude)
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }

            val spanX = max(maxX - minX, 0.0008)
            val spanY = max(maxY - minY, 0.0008)
            val availW = max(240.0, mapRect.width * 0.78)
            val availH = max(240.0, mapRect.height * 0.72)

            val zoomX = log2(availW / (TILE_WORLD_BASE_PX * spanX))
            val zoomY = log2(availH / (TILE_WORLD_BASE_PX * spanY))
            val z = min(zoomX, zoomY).coerceIn(2.2, 11.0)

            return VideoCamera(
                centerX = (minX + maxX) / 2.0,
                centerY = (minY + maxY) / 2.0,
                zoom = z,
                pitch = 0.0,
                bearing = 0.0,
                anchorX = ax,
                anchorY = ay,
            )
        }

        /** 计算跟拍指定行进点与当前路段的相机（支持 3D Flyover 视角）。 */
        fun follow(
            tip: LatLng,
            stretch: List<LatLng>,
            heading: Double,
            flyover: Boolean,
            mapSettings: MapSettings,
            use3DBasemap: Boolean,
            mapRect: CanvasRect,
        ): VideoCamera {
            val tipX = mercatorX(tip.longitude)
            val tipY = mercatorY(tip.latitude)

            var maxDX = 0.0004
            var maxDY = 0.0004
            for (p in stretch) {
                maxDX = max(maxDX, abs(mercatorX(p.longitude) - tipX))
                maxDY = max(maxDY, abs(mercatorY(p.latitude) - tipY))
            }

            val availW = max(240.0, mapRect.width * 0.72)
            val availH = max(240.0, mapRect.height * 0.68)
            val zoomX = log2(availW / (TILE_WORLD_BASE_PX * maxDX * 2.15))
            val zoomY = log2(availH / (TILE_WORLD_BASE_PX * maxDY * 2.15))
            val baseZoom = min(zoomX, zoomY).coerceIn(3.2, 11.6)

            val z: Double
            val pitch: Double
            val bearing: Double
            if (flyover) {
                z = max(baseZoom, min(baseZoom + FLYOVER_ZOOM_IN, FLYOVER_MAX_ZOOM))
                pitch = FLYOVER_PITCH
                bearing = normalizeBearing(heading)
            } else {
                z = baseZoom
                pitch = if (use3DBasemap) mapSettings.targetPitch(max(2.0, baseZoom - 1.0)) else 0.0
                bearing = 0.0
            }

            return VideoCamera(
                centerX = tipX,
                centerY = tipY,
                zoom = z,
                pitch = pitch,
                bearing = bearing,
                anchorX = mapRect.midX,
                anchorY = mapRect.midY,
            )
        }
    }
}
