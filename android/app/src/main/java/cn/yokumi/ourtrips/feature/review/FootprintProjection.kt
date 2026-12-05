package cn.yokumi.ourtrips.feature.review

import cn.yokumi.ourtrips.core.geo.CityBoundary
import cn.yokumi.ourtrips.core.geo.GeoMath
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.TripDTO
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** 足迹版图投影坐标点（像素空间）。 */
data class FootprintPoint(val x: Float, val y: Float)

/** 足迹版图可见经纬度包围盒。 */
data class FootprintBounds(val west: Double, val south: Double, val east: Double, val north: Double)

/**
 * 足迹版图投影与点选命中工具（对齐 iOS `FootprintProjection`）：
 * 支持「自动聚焦到访范围（最小跨度 6.5°×4.5° + 8% 边距）」与「全国（73.5°–135°, 18°–53.5°）」切换，
 * 并提供可逆 `project`/`unproject` 及点亮城市多边形 + 触控半径命中测试。
 */
class FootprintProjection private constructor(
    val west: Double,
    val east: Double,
    val south: Double,
    val north: Double,
    val squeeze: Double,
    val scale: Double,
    val ox: Double,
    val oy: Double,
) {
    val visibleLonLatBounds: FootprintBounds
        get() {
            if (scale <= 0.0) return FootprintBounds(west, south, east, north)
            val marginX = (ox / scale) / squeeze
            val marginY = oy / scale
            return FootprintBounds(
                west = west - marginX,
                south = south - marginY,
                east = east + marginX,
                north = north + marginY,
            )
        }

    fun project(lng: Double, lat: Double): FootprintPoint = FootprintPoint(
        x = (ox + (lng - west) * squeeze * scale).toFloat(),
        y = (oy + (north - lat) * scale).toFloat(),
    )

    fun unproject(x: Float, y: Float): Pair<Double, Double> {
        if (scale <= 0.0) return west to north
        val lng = west + (x.toDouble() - ox) / (scale * squeeze)
        val lat = north - (y.toDouble() - oy) / scale
        return lng to lat
    }

    /** 先用射线法精确命中点亮城市多边形，未命中时回退到 [touchRadiusPx] 内最近的已点亮城市中心。 */
    fun hitTestLitCity(
        x: Float,
        y: Float,
        cities: List<CityBoundary>,
        weights: Map<String, Int>,
        touchRadiusPx: Float,
    ): String? {
        val (lng, lat) = unproject(x, y)
        val litCities = cities.filter { weights[it.id] != null }
        if (litCities.isEmpty()) return null

        for (city in litCities) {
            if (city.contains(lng, lat)) return city.id
        }

        var closestId: String? = null
        var bestDist = touchRadiusPx
        for (city in litCities) {
            val center = project((city.west + city.east) / 2.0, (city.south + city.north) / 2.0)
            val dist = hypot(center.x - x, center.y - y)
            if (dist < bestDist) {
                bestDist = dist
                closestId = city.id
            }
        }
        return closestId
    }

    companion object {
        const val CHINA_WEST = 73.5
        const val CHINA_EAST = 135.0
        const val CHINA_SOUTH = 18.0
        const val CHINA_NORTH = 53.5
        private const val MIN_SPAN_LNG = 6.5
        private const val MIN_SPAN_LAT = 4.5
        private const val MARGIN_RATIO = 0.08

        fun create(
            widthPx: Float,
            heightPx: Float,
            paddingPx: Float,
            cities: List<CityBoundary>,
            weights: Map<String, Int>,
            trips: List<TripDTO>,
            placeCoordinates: List<LatLng>,
            fitToVisited: Boolean,
        ): FootprintProjection {
            val litCities = cities.filter { weights[it.id] != null }
            var w = CHINA_WEST
            var e = CHINA_EAST
            var s = CHINA_SOUTH
            var n = CHINA_NORTH

            if (fitToVisited && (litCities.isNotEmpty() || placeCoordinates.isNotEmpty() || trips.isNotEmpty())) {
                var minLng = Double.POSITIVE_INFINITY
                var maxLng = Double.NEGATIVE_INFINITY
                var minLat = Double.POSITIVE_INFINITY
                var maxLat = Double.NEGATIVE_INFINITY

                for (city in litCities) {
                    minLng = min(minLng, city.west)
                    maxLng = max(maxLng, city.east)
                    minLat = min(minLat, city.south)
                    maxLat = max(maxLat, city.north)
                }
                for (coord in placeCoordinates) {
                    minLng = min(minLng, coord.longitude)
                    maxLng = max(maxLng, coord.longitude)
                    minLat = min(minLat, coord.latitude)
                    maxLat = max(maxLat, coord.latitude)
                }
                for (trip in trips) {
                    for (seg in trip.segments) {
                        for (coord in GeoMath.coordinates(seg)) {
                            minLng = min(minLng, coord.longitude)
                            maxLng = max(maxLng, coord.longitude)
                            minLat = min(minLat, coord.latitude)
                            maxLat = max(maxLat, coord.latitude)
                        }
                    }
                }

                if (minLng.isFinite() && maxLng.isFinite() && minLat.isFinite() && maxLat.isFinite()) {
                    val rawSpanLng = maxLng - minLng
                    val rawSpanLat = maxLat - minLat
                    if (rawSpanLng < MIN_SPAN_LNG) {
                        val pad = (MIN_SPAN_LNG - rawSpanLng) / 2.0
                        minLng -= pad
                        maxLng += pad
                    }
                    if (rawSpanLat < MIN_SPAN_LAT) {
                        val pad = (MIN_SPAN_LAT - rawSpanLat) / 2.0
                        minLat -= pad
                        maxLat += pad
                    }
                    val marginLng = (maxLng - minLng) * MARGIN_RATIO
                    val marginLat = (maxLat - minLat) * MARGIN_RATIO
                    w = minLng - marginLng
                    e = maxLng + marginLng
                    s = minLat - marginLat
                    n = maxLat + marginLat
                }
            } else if (litCities.isNotEmpty()) {
                w = min(w, litCities.minOf { it.west })
                e = max(e, litCities.maxOf { it.east })
                s = min(s, litCities.minOf { it.south })
                n = max(n, litCities.maxOf { it.north })
            }

            val midLatRad = ((s + n) / 2.0) * PI / 180.0
            val squeeze = max(0.3, cos(midLatRad))
            val spanX = max((e - w) * squeeze, 1.0)
            val spanY = max(n - s, 1.0)
            val usableW = max(1.0, widthPx.toDouble() - paddingPx.toDouble() * 2.0)
            val usableH = max(1.0, heightPx.toDouble() - paddingPx.toDouble() * 2.0)
            val scale = min(usableW / spanX, usableH / spanY)
            val ox = (widthPx.toDouble() - spanX * scale) / 2.0
            val oy = (heightPx.toDouble() - spanY * scale) / 2.0

            return FootprintProjection(
                west = w,
                east = e,
                south = s,
                north = n,
                squeeze = squeeze,
                scale = scale,
                ox = ox,
                oy = oy,
            )
        }
    }
}
