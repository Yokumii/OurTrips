package cn.yokumi.ourtrips.core.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 雾效透明度曲线与几何工具，数值与 iOS/Web 公式逐点对齐。 */
class FogOfWarMathTest {

    @Test
    fun `fog opacity matches the web curve`() {
        assertEquals(FogOfWar.FOG_BASE_OPACITY, FogOfWar.fogOpacity(0), 1e-9)
        // 一次到访即减半：0.22 * 0.6
        assertEquals(0.132, FogOfWar.fogOpacity(1), 1e-9)
        // 约 20 次完全点亮。
        assertEquals(0.0, FogOfWar.fogOpacity(20), 1e-9)
        // 中间段单调下降。
        assertTrue(FogOfWar.fogOpacity(2) < 0.132)
        assertTrue(FogOfWar.fogOpacity(10) < FogOfWar.fogOpacity(2))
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
