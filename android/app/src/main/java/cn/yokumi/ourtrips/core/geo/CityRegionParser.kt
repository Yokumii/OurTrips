package cn.yokumi.ourtrips.core.geo

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** 内置 `cities.json` 的最小 GeoJSON 解析模型。 */
@Serializable
internal data class RawFeatureCollection(val features: List<RawFeature> = emptyList())

@Serializable
internal data class RawFeature(val properties: RawProperties = RawProperties(), val geometry: RawGeometry)

@Serializable
internal data class RawProperties(
    val id: String = "",
    val name: String = "",
    val cx: Double = 0.0,
    val cy: Double = 0.0,
    /** iOS 端跳过 fogged 标记的城市（不参与雾效与边界渲染）。 */
    val fogged: Boolean? = null,
)

@Serializable
internal data class RawGeometry(val type: String = "", val coordinates: JsonElement = JsonNull)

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

/** 雾效统计结果：命中的城市数、省份数、各城市权重与计数前列的城市。 */
data class FogOfWarResult(
    val citiesCount: Int,
    val provincesCount: Int,
    val weights: Map<String, Int>,
    val topCities: List<TopCity>,
) {
    data class TopCity(val id: String, val name: String, val count: Int)
}

/** 城市边界解析；输入为 cities.json 的文本。 */
internal object CityRegionParser {

    /** 解析失败（无 polygon 或缺字段）的 feature 会被跳过而不是抛错。 */
    fun parse(json: String): List<CityBoundary> {
        val raw = runCatching {
            OurTripsGeoJson.decodeFromString<RawFeatureCollection>(json)
        }.getOrNull() ?: return emptyList()

        val result = mutableListOf<CityBoundary>()
        for (feature in raw.features) {
            if (feature.properties.fogged == true) continue
            val polygons = feature.geometry.toPolygons()
            if (polygons.isEmpty()) continue

            var west = Double.MAX_VALUE
            var east = -Double.MAX_VALUE
            var south = Double.MAX_VALUE
            var north = -Double.MAX_VALUE
            for (polygon in polygons) {
                for (ring in polygon) {
                    for ((lng, lat) in ring) {
                        if (lng < west) west = lng
                        if (lng > east) east = lng
                        if (lat < south) south = lat
                        if (lat > north) north = lat
                    }
                }
            }
            if (west > east || south > north) continue

            val name = feature.properties.name
            result += CityBoundary(
                id = feature.properties.id,
                name = name,
                shortName = shortName(name),
                polygons = polygons,
                west = west,
                south = south,
                east = east,
                north = north,
            )
        }
        return result
    }

    // 去除城市后缀："石家庄市" → "石家庄"（与 iOS GeoMath.stripCitySuffix 的后缀与顺序一致）。
    private fun shortName(name: String): String {
        val suffixes = listOf("特别行政区", "自治州", "地区", "市", "盟")
        for (suffix in suffixes) {
            if (name.endsWith(suffix)) return name.removeSuffix(suffix)
        }
        return name
    }

    /**
     * GeoJSON 坐标归一化为 `[[polygon][ring][(lng,lat)]]`：
     * Polygon 的坐标是 `[ring][point]`（单多边形），MultiPolygon 直接是 `[polygon][ring][point]`。
     */
    private fun RawGeometry.toPolygons(): List<List<List<Pair<Double, Double>>>> {
        val root = coordinates as? JsonArray ?: return emptyList()
        return when (type) {
            "Polygon" -> root.asRings()?.let { rings -> listOf(rings) } ?: emptyList()
            "MultiPolygon" -> root.asPolygons()
            else -> emptyList()
        }
    }

    private fun JsonArray.asPolygons(): List<List<List<Pair<Double, Double>>>> =
        mapNotNull { polygon -> (polygon as? JsonArray)?.asRings() }

    private fun JsonArray.asRings(): List<List<Pair<Double, Double>>>? =
        mapNotNull { ring -> (ring as? JsonArray)?.asRing() }.takeIf { it.isNotEmpty() }

    private fun JsonArray.asRing(): List<Pair<Double, Double>>? =
        mapNotNull { point -> (point as? JsonArray)?.asPoint() }.takeIf { it.size >= 3 }

    private fun JsonArray.asPoint(): Pair<Double, Double>? {
        if (size < 2) return null
        val lng = (get(0) as? JsonPrimitive)?.doubleOrNull ?: return null
        val lat = (get(1) as? JsonPrimitive)?.doubleOrNull ?: return null
        return lng to lat
    }
}

private val OurTripsGeoJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
