package cn.yokumi.ourtrips.core.geo

import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.core.model.RouteSegment
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** 经纬度坐标（WGS-84）。 */
data class LatLng(val latitude: Double, val longitude: Double)

/**
 * 地图与路线相关的几何工具，移植自 iOS GeoMath 的地图部分。
 */
object GeoMath {

    private const val MAX_MERCATOR_LAT = 85.051129
    private const val MIRROR_SPREAD_EPSILON = 1e-5

    /** Web Mercator 归一化纵坐标（`[-1.0, 1.0]` 对应约 `[-85.051129°, 85.051129°]`）。 */
    fun mercatorYNormalized(lat: Double): Double {
        val clamped = lat.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT)
        val rad = clamped * PI / 180.0
        return ln(tan(PI / 4.0 + rad / 2.0)) / PI
    }

    /** Web Mercator 归一化纵坐标反解为纬度（度）。 */
    fun inverseMercatorYNormalized(y: Double): Double = (2.0 * atan(exp(y * PI)) - PI / 2.0) * 180.0 / PI

    /** 判断路径点集是否相对当前前进点 [tip] 存在有效空间展开。 */
    fun isSpreadFromTip(tip: LatLng, stretch: List<LatLng>): Boolean = stretch.any {
        abs(it.latitude - tip.latitude) > MIRROR_SPREAD_EPSILON ||
            abs(it.longitude - tip.longitude) > MIRROR_SPREAD_EPSILON
    }

    /** 以 [tip] 为中心对 [stretch] 做中心对称镜像，保证回放跟拍时起终点与前进点同时居中入框。 */
    fun mirrorCoordinatesAroundTip(tip: LatLng, stretch: List<LatLng>): List<LatLng> {
        val mirrored = ArrayList<LatLng>(stretch.size * 2 + 1)
        mirrored.add(tip)
        for (c in stretch) {
            mirrored.add(c)
            mirrored.add(
                LatLng(
                    latitude = (2.0 * tip.latitude - c.latitude).coerceIn(-85.0, 85.0),
                    longitude = (2.0 * tip.longitude - c.longitude).coerceIn(-180.0, 180.0),
                ),
            )
        }
        return mirrored
    }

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
