package cn.yokumi.ourtrips.feature.playback.export

import cn.yokumi.ourtrips.core.geo.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 静态栅格瓦片坐标换算与预算规划单元测试。 */
class MapboxTileMathTest {

    @Test
    fun `tileXY clamps extremes and maps known coordinates accurately`() {
        // 0 级全图只有 (0, 0)
        assertEquals(0 to 0, MapboxTileMath.tileXY(lat = 30.2587, lng = 120.1510, z = 0))

        // 1 级四象限：东北象限为 (1, 0)，西南象限为 (0, 1)
        assertEquals(1 to 0, MapboxTileMath.tileXY(lat = 30.0, lng = 120.0, z = 1))
        assertEquals(0 to 1, MapboxTileMath.tileXY(lat = -30.0, lng = -120.0, z = 1))

        // 极点越界坐标应安全收敛在合法索引范围内
        val (xPole, yPole) = MapboxTileMath.tileXY(lat = 90.0, lng = 180.0, z = 4)
        assertTrue(xPole in 0..15)
        assertTrue(yPole in 0..15)
    }

    @Test
    fun `planTileKeys respects empty input and total tile budget`() {
        val portrait = CanvasSize(width = 1080.0, height = 1920.0)
        assertTrue(MapboxTileMath.planTileKeys(emptyList(), emptyList(), portrait).isEmpty())

        val wideRoute = listOf(
            LatLng(30.2587, 120.1510),
            LatLng(31.2400, 121.4900),
            LatLng(39.9042, 116.4074),
            LatLng(22.5431, 114.0579),
            LatLng(30.5728, 104.0668),
            LatLng(34.3416, 108.9398),
            LatLng(25.0389, 102.7183),
        )
        val keys = MapboxTileMath.planTileKeys(
            routePoints = wideRoute,
            stopCoords = wideRoute,
            canvasSize = portrait,
        )
        assertTrue(keys.isNotEmpty())
        assertTrue(keys.size <= MapboxTileMath.MAX_TOTAL_TILES)
        // 去重无重复键
        assertEquals(keys.size, keys.toSet().size)
        // 至少包含全览级与精细级两个缩放档位
        assertTrue(keys.map { it.z }.distinct().size >= 2)
    }
}
