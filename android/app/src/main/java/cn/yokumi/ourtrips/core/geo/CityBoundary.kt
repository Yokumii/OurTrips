package cn.yokumi.ourtrips.core.geo

/**
 * 城市边界：多边形环集合 `[polygon][ring][(lng, lat)]` 与包围盒，来自 cities.json（370 个中国地级市）。
 */
data class CityBoundary(
    val id: String,
    val name: String,
    val shortName: String,
    val polygons: List<List<List<Pair<Double, Double>>>>,
    val west: Double,
    val south: Double,
    val east: Double,
    val north: Double,
) {
    /** 包围盒粗筛 + 射线法精确判定：落入任一多边形外环且不在其内环（洞）内返回 true。 */
    fun contains(lng: Double, lat: Double): Boolean {
        if (lng !in west..east || lat !in south..north) return false
        for (polygon in polygons) {
            val outer = polygon.firstOrNull() ?: continue
            if (ringContains(outer, lng, lat)) {
                var inHole = false
                for (i in 1 until polygon.size) {
                    if (ringContains(polygon[i], lng, lat)) {
                        inHole = true
                        break
                    }
                }
                if (!inHole) return true
            }
        }
        return false
    }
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
