package cn.yokumi.ourtrips.feature.review

import cn.yokumi.ourtrips.core.geo.CityBoundary
import cn.yokumi.ourtrips.core.geo.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 足迹版图投影与点选命中测试：最小跨度补齐、全国视野切换、正逆投影可逆性、多边形与触控半径命中。 */
class ReviewFootprintProjectionTest {

    private val hangzhou = CityBoundary(
        id = "330100",
        name = "杭州市",
        shortName = "杭州",
        polygons = listOf(
            listOf(
                listOf(119.8 to 30.5, 120.6 to 30.5, 120.6 to 29.9, 119.8 to 29.9, 119.8 to 30.5),
            ),
        ),
        west = 119.8,
        south = 29.9,
        east = 120.6,
        north = 30.5,
    )

    private val doughnutCity = CityBoundary(
        id = "990001",
        name = "环城",
        shortName = "环城",
        polygons = listOf(
            listOf(
                // 外环 100..104, 30..34
                listOf(100.0 to 34.0, 104.0 to 34.0, 104.0 to 30.0, 100.0 to 30.0, 100.0 to 34.0),
                // 内洞 101..103, 31..33
                listOf(101.0 to 33.0, 103.0 to 33.0, 103.0 to 31.0, 101.0 to 31.0, 101.0 to 33.0),
            ),
        ),
        west = 100.0,
        south = 30.0,
        east = 104.0,
        north = 34.0,
    )

    @Test
    fun `auto fit pads small region to minimum 6_5 by 4_5 span plus 8 percent margin`() {
        val projection = FootprintProjection.create(
            widthPx = 600f,
            heightPx = 400f,
            paddingPx = 14f,
            cities = listOf(hangzhou),
            weights = mapOf("330100" to 3),
            trips = emptyList(),
            placeCoordinates = listOf(LatLng(latitude = 30.2, longitude = 120.2)),
            fitToVisited = true,
        )

        val expectedSpanLng = 6.5 * 1.16
        val expectedSpanLat = 4.5 * 1.16
        assertEquals(expectedSpanLng, projection.east - projection.west, 1e-6)
        assertEquals(expectedSpanLat, projection.north - projection.south, 1e-6)
    }

    @Test
    fun `nationwide mode keeps full china viewport bounds`() {
        val projection = FootprintProjection.create(
            widthPx = 600f,
            heightPx = 400f,
            paddingPx = 14f,
            cities = listOf(hangzhou),
            weights = mapOf("330100" to 3),
            trips = emptyList(),
            placeCoordinates = listOf(LatLng(latitude = 30.2, longitude = 120.2)),
            fitToVisited = false,
        )

        assertEquals(FootprintProjection.CHINA_WEST, projection.west, 1e-6)
        assertEquals(FootprintProjection.CHINA_EAST, projection.east, 1e-6)
        assertEquals(FootprintProjection.CHINA_SOUTH, projection.south, 1e-6)
        assertEquals(FootprintProjection.CHINA_NORTH, projection.north, 1e-6)
    }

    @Test
    fun `project and unproject are exact inverses`() {
        val projection = FootprintProjection.create(
            widthPx = 800f,
            heightPx = 500f,
            paddingPx = 14f,
            cities = listOf(hangzhou),
            weights = mapOf("330100" to 2),
            trips = emptyList(),
            placeCoordinates = emptyList(),
            fitToVisited = true,
        )

        val pt = projection.project(120.15, 30.28)
        val (lng, lat) = projection.unproject(pt.x, pt.y)
        assertEquals(120.15, lng, 1e-4)
        assertEquals(30.28, lat, 1e-4)
    }

    @Test
    fun `hit test matches lit city polygon ignores holes and falls back to touch radius`() {
        val cities = listOf(hangzhou, doughnutCity)
        val weights = mapOf("330100" to 4, "990001" to 2)
        val projection = FootprintProjection.create(
            widthPx = 800f,
            heightPx = 500f,
            paddingPx = 14f,
            cities = cities,
            weights = weights,
            trips = emptyList(),
            placeCoordinates = emptyList(),
            fitToVisited = false,
        )

        // 命中杭州多边形内部
        val hzCenter = projection.project(120.2, 30.2)
        assertEquals("330100", projection.hitTestLitCity(hzCenter.x, hzCenter.y, cities, weights, touchRadiusPx = 18f))

        // 命中环形城市外环区域
        val ringPt = projection.project(100.5, 32.0)
        assertEquals("990001", projection.hitTestLitCity(ringPt.x, ringPt.y, cities, weights, touchRadiusPx = 1f))

        // 环形城市内洞区域（偏离外接矩形中心且极小半径不触发回退）应未命中
        val holePt = projection.project(102.5, 32.5)
        assertNull(projection.hitTestLitCity(holePt.x, holePt.y, cities, weights, touchRadiusPx = 0.5f))

        // 杭州边界外但在 18px 触控半径内回退命中杭州中心
        val nearHz = FootprintPoint(hzCenter.x + 12f, hzCenter.y)
        assertEquals("330100", projection.hitTestLitCity(nearHz.x, nearHz.y, cities, weights, touchRadiusPx = 18f))

        // 远离所有已点亮城市返回 null
        val farAway = projection.project(80.0, 45.0)
        assertNull(projection.hitTestLitCity(farAway.x, farAway.y, cities, weights, touchRadiusPx = 18f))
        assertTrue(projection.visibleLonLatBounds.west <= projection.west)
    }
}
