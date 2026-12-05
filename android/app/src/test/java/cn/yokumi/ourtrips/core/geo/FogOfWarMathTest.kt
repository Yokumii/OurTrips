package cn.yokumi.ourtrips.core.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 雾效点亮强度曲线与几何工具，数值与 iOS 矢量地图公式逐点对齐。 */
class FogOfWarMathTest {

    @Test
    fun `fog intensity scales with square root of weight ratio`() {
        assertEquals(0.0, FogOfWar.fogIntensity(weight = 0, maxWeight = 10), 1e-9)
        assertEquals(0.0, FogOfWar.fogIntensity(weight = -2, maxWeight = 10), 1e-9)
        // weight / maxWeight = 1/4 → 0.22 + 0.52 * 0.5 = 0.48
        assertEquals(0.48, FogOfWar.fogIntensity(weight = 1, maxWeight = 4), 1e-9)
        // 最大权重城市达到上限 0.22 + 0.52 = 0.74
        assertEquals(0.74, FogOfWar.fogIntensity(weight = 10, maxWeight = 10), 1e-9)
        // 中间段单调递增
        assertTrue(FogOfWar.fogIntensity(1, 10) < FogOfWar.fogIntensity(4, 10))
        assertTrue(FogOfWar.fogIntensity(4, 10) < FogOfWar.fogIntensity(10, 10))
        // 越界输入被钳制到上限，避免非法的 alpha 值
        assertEquals(0.74, FogOfWar.fogIntensity(weight = 20, maxWeight = 10), 1e-9)
        assertEquals(0.74, FogOfWar.fogIntensity(weight = 1, maxWeight = 0), 1e-9)
    }

    @Test
    fun `mapbox fog opacity clears logarithmically from 0_22 to 0`() {
        assertEquals(0.22, FogOfWar.fogOpacity(0), 1e-9)
        assertEquals(0.22, FogOfWar.fogOpacity(-1), 1e-9)
        // 首访：0.22 * 0.6 = 0.132
        assertEquals(0.132, FogOfWar.fogOpacity(1), 1e-9)
        // 随权重增加单调递减，20 条及以上完全拨开
        assertTrue(FogOfWar.fogOpacity(2) < FogOfWar.fogOpacity(1))
        assertTrue(FogOfWar.fogOpacity(8) < FogOfWar.fogOpacity(2))
        assertEquals(0.0, FogOfWar.fogOpacity(20), 1e-9)
        assertEquals(0.0, FogOfWar.fogOpacity(50), 1e-9)
    }

    @Test
    fun `great circle arc bows between two far points`() {
        val from = LatLng(latitude = 39.9, longitude = 116.4) // 北京
        val to = LatLng(latitude = 31.2, longitude = 121.5) // 上海
        val arc = GeoMath.greatCircleArc(from, to)

        assertEquals(33, arc.size)
        assertEquals(from.latitude, arc.first().latitude, 1e-9)
        assertEquals(to.latitude, arc.last().latitude, 1e-9)
        // 中点的纬度高于直线插值（向北凸）。
        val mid = arc[arc.size / 2]
        val straightMid = (from.latitude + to.latitude) / 2
        assertTrue(mid.latitude > straightMid)
    }

    @Test
    fun `distance km matches the known beijing shanghai span`() {
        val from = LatLng(latitude = 39.9, longitude = 116.4)
        val to = LatLng(latitude = 31.2, longitude = 121.5)
        val dist = GeoMath.distanceKm(from, to)
        assertTrue("actual=$dist", dist in 1050.0..1120.0)
    }

    @Test
    fun `point to segment distance handles degenerate and slanted segments`() {
        assertEquals(
            3f,
            GeoMath.pointToSegmentDistance(3f, 0f, 0f, 0f, 0f, 0f),
            1e-4f,
        )
        // 竖直段 x=2，点 (5, 1) 距离为 3。
        assertEquals(
            3f,
            GeoMath.pointToSegmentDistance(5f, 1f, 2f, 0f, 2f, 4f),
            1e-4f,
        )
    }
}
