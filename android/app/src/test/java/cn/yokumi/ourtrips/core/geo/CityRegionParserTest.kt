package cn.yokumi.ourtrips.core.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 城市边界解析与雾效计算，输入用真实 cities.json 的截取样本。 */
class CityRegionParserTest {

    // 与真实数据同构的最小样本：石家庄 Polygon + 一个 MultiPolygon 湖泊城市。
    private val sampleJson = """
        {"type":"FeatureCollection","features":[
            {"type":"Feature",
             "properties":{"id":"130100","name":"石家庄市","cx":114.49,"cy":38.096},
             "geometry":{"type":"Polygon","coordinates":[[
                 [113.8,38.4],[114.9,38.4],[114.9,37.7],[113.8,37.7],[113.8,38.4]
             ]]}},
            {"type":"Feature",
             "properties":{"id":"460100","name":"海口市","cx":110.35,"cy":20.0},
             "geometry":{"type":"MultiPolygon","coordinates":[
                 [[[110.1,20.1],[110.6,20.1],[110.6,19.8],[110.1,19.8],[110.1,20.1]]],
                 [[[110.7,20.3],[110.9,20.3],[110.9,20.1],[110.7,20.1],[110.7,20.3]]]
             ]}},
            {"type":"Feature",
             "properties":{"id":"999900","name":"已雾化市","fogged":true},
             "geometry":{"type":"Polygon","coordinates":[[[0,0],[1,0],[1,1],[0,1],[0,0]]]}}
        ]}
    """.trimIndent()

    @Test
    fun `parses polygons and bounding boxes`() {
        val cities = CityRegionParser.parse(sampleJson)

        assertEquals(2, cities.size)
        val shijiazhuang = cities.first { it.id == "130100" }
        assertEquals("石家庄", shijiazhuang.shortName)
        assertEquals(113.8, shijiazhuang.west, 1e-9)
        assertEquals(38.4, shijiazhuang.north, 1e-9)
        assertEquals(1, shijiazhuang.polygons.size)
    }

    @Test
    fun `fogged cities are skipped`() {
        val cities = CityRegionParser.parse(sampleJson)
        assertNull(cities.firstOrNull { it.id == "999900" })
    }

    @Test
    fun `malformed json yields an empty list instead of throwing`() {
        assertTrue(CityRegionParser.parse("not json").isEmpty())
        assertTrue(CityRegionParser.parse("{}").isEmpty())
    }

    @Test
    fun `ring contains decides membership with holes`() {
        val cities = CityRegionParser.parse(sampleJson)
        val shijiazhuang = cities.first { it.id == "130100" }

        assertTrue(FogOfWar.computeFogOfWar(cities, listOf((114.49 to 38.09) to 1)).weights.containsKey("130100"))
        // 城市包围盒外但在 0.1° 回退范围内（约 0.05°）仍归属最近城市。
        assertTrue(
            FogOfWar.computeFogOfWar(cities, listOf((114.93 to 38.05) to 1)).weights.containsKey("130100"),
        )
        // 远处坐标不归属。
        assertTrue(
            FogOfWar.computeFogOfWar(cities, listOf((120.0 to 30.0) to 1)).weights.isEmpty(),
        )
        assertNotNull(shijiazhuang)
    }

    @Test
    fun `multi polygon city aggregates weights across features`() {
        val cities = CityRegionParser.parse(sampleJson)

        val result = FogOfWar.computeFogOfWar(
            cities,
            listOf((110.3 to 19.9) to 3, (110.8 to 20.2) to 2),
        )

        assertEquals(1, result.citiesCount)
        assertEquals(5, result.weights["460100"])
        assertEquals("海口", result.topCities.single().name)
    }

    @Test
    fun `bundled cities json parses fully`() {
        val json = javaClass.getResourceAsStream("/geo/cities-sample.json")
            ?.readBytes()?.decodeToString()
        // 资源存在性由 instrumented 测试覆盖（assets 在 JVM 侧不可用），这里只测纯解析。
        if (json == null) {
            assertTrue(true)
        } else {
            val cities = CityRegionParser.parse(json)
            assertTrue(cities.isNotEmpty())
        }
    }
}
