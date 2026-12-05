package cn.yokumi.ourtrips.core.geo

import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/** 雾效统计结果：命中的城市数、省份数、各城市权重与计数前列的城市。 */
data class FogOfWarResult(
    val citiesCount: Int,
    val provincesCount: Int,
    val weights: Map<String, Int>,
    val topCities: List<TopCity>,
) {
    data class TopCity(val id: String, val name: String, val count: Int)
}

/**
 * 雾效（Fog of War）计算，行为与 iOS CityRegionsStore / VectorFootprintMapView 一致。
 */
object FogOfWar {

    // Mapbox 迷雾图层透明度曲线（对齐 Web `fog-layer.ts` 与 iOS `CityRegionsStore.fogOpacity`）：
    // 未到访 0.22，首访（weight = 1）为 0.22 × 0.6 = 0.132，随记录增多按对数平滑消散，约 20 条记录归零。
    const val FOG_BASE_OPACITY: Double = 0.22
    private const val FOG_FIRST_VISIT_SCALE: Double = 0.6
    private val FOG_CLEAR_LOG_THRESHOLD: Double = ln(21.0)
    private val LOG_TWO: Double = ln(2.0)

    /** Mapbox 迷雾图层的城市填充不透明度；未到访返回 [FOG_BASE_OPACITY]，访问越多越透明。 */
    fun fogOpacity(weight: Int): Double {
        if (weight <= 0) return FOG_BASE_OPACITY
        val firstOpacity = FOG_BASE_OPACITY * FOG_FIRST_VISIT_SCALE
        if (weight == 1) return firstOpacity
        val logVal = ln((1 + weight).toDouble())
        if (logVal >= FOG_CLEAR_LOG_THRESHOLD) return 0.0
        val frac = ((logVal - LOG_TWO) / (FOG_CLEAR_LOG_THRESHOLD - LOG_TWO)).coerceIn(0.0, 1.0)
        return firstOpacity * (1.0 - frac)
    }

    // 点亮城市填充强度曲线（对齐 iOS VectorFootprintMapView）：
    // 未到访为 0；已到访从 0.22 起步，随 sqrt(weight / maxWeight) 柔和递增至最高 0.74。
    private const val LIT_BASE_INTENSITY: Double = 0.22
    private const val LIT_WEIGHT_SPAN: Double = 0.52

    /** 已到访城市的填充透明度强度；[weight] ≤ 0 返回 0，其余落在 `(0.22, 0.74]`。 */
    fun fogIntensity(weight: Int, maxWeight: Int): Double {
        if (weight <= 0) return 0.0
        val denominator = max(1, maxWeight).toDouble()
        val ratio = (weight.toDouble() / denominator).coerceIn(0.0, 1.0)
        return LIT_BASE_INTENSITY + LIT_WEIGHT_SPAN * sqrt(ratio)
    }

    /**
     * 按坐标（带权重，至少为 1）统计命中的城市；
     * 找不到归属时按 ~0.1°（约 10 km）的距离回退到最近的城市边界（海岸线上的点位）。
     */
    fun computeFogOfWar(
        cities: List<CityBoundary>,
        weightedCoordinates: List<Pair<Pair<Double, Double>, Int>>,
    ): FogOfWarResult {
        if (cities.isEmpty() || weightedCoordinates.isEmpty()) {
            return FogOfWarResult(citiesCount = 0, provincesCount = 0, weights = emptyMap(), topCities = emptyList())
        }
        val weights = HashMap<String, Int>()
        for ((coordinate, rawWeight) in weightedCoordinates) {
            val weight = max(1, rawWeight)
            val match = findCity(cities, coordinate.first, coordinate.second) ?: continue
            weights[match.id] = (weights[match.id] ?: 0) + weight
        }
        val byId = cities.associateBy { it.id }
        val provinces = weights.keys.map { it.take(2) }.toSet()
        val top = weights.map { (id, count) ->
            FogOfWarResult.TopCity(id = id, name = byId[id]?.shortName ?: id, count = count)
        }.sortedWith(
            compareByDescending<FogOfWarResult.TopCity> { it.count }.thenBy { it.name },
        )
        return FogOfWarResult(
            citiesCount = weights.size,
            provincesCount = provinces.size,
            weights = weights,
            topCities = top,
        )
    }

    /** 包围盒粗筛 + 射线法精确判定；全部未命中时回退到 0.1° 内最近边界。 */
    private fun findCity(cities: List<CityBoundary>, lng: Double, lat: Double): CityBoundary? {
        for (city in cities) {
            if (lng < city.west || lng > city.east || lat < city.south || lat > city.north) continue
            if (containsPoint(city, lng, lat)) return city
        }
        var nearest: CityBoundary? = null
        var bestDist = 0.1
        for (city in cities) {
            if (lng < city.west - bestDist || lng > city.east + bestDist) continue
            if (lat < city.south - bestDist || lat > city.north + bestDist) continue
            for (polygon in city.polygons) {
                for (ring in polygon) {
                    for (i in 1 until ring.size) {
                        val d = segmentDistance(lng, lat, ring[i - 1], ring[i])
                        if (d < bestDist) {
                            bestDist = d
                            nearest = city
                        }
                    }
                }
            }
        }
        return nearest
    }

    /** 射线法：外环命中且不在任一内环（洞）内才算属于该城市。 */
    private fun containsPoint(city: CityBoundary, lng: Double, lat: Double): Boolean {
        for (polygon in city.polygons) {
            val outer = polygon.firstOrNull() ?: continue
            if (ringContains(outer, lng, lat)) {
                val inHole = polygon.drop(1).any { ringContains(it, lng, lat) }
                if (!inHole) return true
            }
        }
        return false
    }

    private fun ringContains(ring: List<Pair<Double, Double>>, x: Double, y: Double): Boolean {
        if (ring.size < 3) return false
        var inside = false
        var j = ring.size - 1
        for (i in ring.indices) {
            val (x1, y1) = ring[i]
            val (x2, y2) = ring[j]
            if ((y1 > y) != (y2 > y) && x < (x2 - x1) * (y - y1) / (y2 - y1) + x1) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    private fun segmentDistance(px: Double, py: Double, a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
        val dx = b.first - a.first
        val dy = b.second - a.second
        val lenSq = dx * dx + dy * dy
        val t = if (lenSq == 0.0) 0.0 else (((px - a.first) * dx + (py - a.second) * dy) / lenSq).coerceIn(0.0, 1.0)
        return hypot(px - (a.first + t * dx), py - (a.second + t * dy))
    }
}
