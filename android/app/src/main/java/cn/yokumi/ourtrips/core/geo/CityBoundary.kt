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
)
