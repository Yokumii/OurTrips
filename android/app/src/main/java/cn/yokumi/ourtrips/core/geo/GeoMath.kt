package cn.yokumi.ourtrips.core.geo

import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.core.model.RouteSegment
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** 经纬度坐标（WGS-84）。 */
data class LatLng(val latitude: Double, val longitude: Double)

/**
 * 地图与路线相关的几何工具，移植自 iOS GeoMath 的地图部分。
 */
object GeoMath {

    /** GeoJSON `[经度, 纬度]` 坐标列表 → 坐标点；直线且为飞机/轮渡的两点段展开为大圆弧，与 iOS 一致。 */
    fun coordinates(segment: RouteSegment): List<LatLng> {
        val raw = segment.coordinates
            .filter { it.size >= 2 }
            .map { LatLng(latitude = it[1], longitude = it[0]) }
        return if (segment.straight && (segment.mode == RouteMode.PLANE || segment.mode == RouteMode.FERRY) &&
            raw.size == 2
        ) {
            greatCircleArc(from = raw.first(), to = raw.last())
        } else {
            raw
        }
    }

    /** 两点直线段在地图上画成带弧度的大圆弧（距离越远弧度越高，上限约 2.2°）。 */
    fun greatCircleArc(from: LatLng, to: LatLng, steps: Int = 32): List<LatLng> {
        val dist = distanceKm(from, to)
        val arch = min(dist / 2000.0, 1.0) * 2.2
        return (0..steps).map { i ->
            val t = i.toDouble() / steps
            val lng = from.longitude + (to.longitude - from.longitude) * t
            val lat = from.latitude + (to.latitude - from.latitude) * t + sin(t * PI) * arch
            LatLng(latitude = lat, longitude = lng)
        }
    }

    /** Haversine 距离（公里）。 */
    fun distanceKm(from: LatLng, to: LatLng): Double {
        val earthRadius = 6371.0
        val dLat = (to.latitude - from.latitude) * PI / 180.0
        val dLng = (to.longitude - from.longitude) * PI / 180.0
        val a = sin(dLat / 2).pow(2) +
            cos(from.latitude * PI / 180) * cos(to.latitude * PI / 180) * sin(dLng / 2).pow(2)
        return 2 * earthRadius * atan2(sqrt(a), sqrt(1 - a))
    }

    /** 两点间的初始大圆航向角（0–360°，正北为 0°，顺时针递增），对齐 iOS `GeoMath.bearingDegrees`。 */
    fun bearingDegrees(from: LatLng, to: LatLng): Double {
        val lat1 = from.latitude * PI / 180.0
        val lat2 = to.latitude * PI / 180.0
        val dLng = (to.longitude - from.longitude) * PI / 180.0
        val y = sin(dLng) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLng)
        val deg = atan2(y, x) * 180.0 / PI
        return ((deg % 360.0) + 360.0) % 360.0
    }

    /** 屏幕空间里点到线段的最短距离。 */
    fun pointToSegmentDistance(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val lenSq = dx * dx + dy * dy
        if (lenSq <= 0.0001f) {
            return hypot(px - ax, py - ay)
        }
        val t = (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }

    /** 将经纬度格式化为带方向后缀的度分字符串（如 `30.2741°N, 120.1551°E`。 */
    fun formatCoordinate(latitude: Double, longitude: Double): String {
        val latDir = if (latitude >= 0.0) "N" else "S"
        val lngDir = if (longitude >= 0.0) "E" else "W"
        return String.format(Locale.ROOT, "%.4f°%s, %.4f°%s", abs(latitude), latDir, abs(longitude), lngDir)
    }
}
