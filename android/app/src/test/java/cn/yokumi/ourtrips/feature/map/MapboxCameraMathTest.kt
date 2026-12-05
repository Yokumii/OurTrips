package cn.yokumi.ourtrips.feature.map

import cn.yokumi.ourtrips.core.geo.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mapbox 墨卡托相机适配算法单元测试，对齐 iOS `fittedViewport`。 */
class MapboxCameraMathTest {

    @Test
    fun `empty coordinates fall back to default China overview`() {
        val camera = MapboxCameraMath.fittedCamera(
            coords = emptyList(),
            widthDp = 390.0,
            heightDp = 844.0,
            pitchForZoom = { 12.0 },
        )
        assertEquals(MapboxCameraMath.DEFAULT_CENTER, camera.center)
        assertEquals(MapboxCameraMath.DEFAULT_ZOOM, camera.zoom, 1e-9)
        assertEquals(12.0, camera.pitch, 1e-9)
    }

    @Test
    fun `single coordinate focuses directly with clamped zoom`() {
        val point = LatLng(latitude = 31.23, longitude = 121.47)
        val camera = MapboxCameraMath.fittedCamera(
            coords = listOf(point),
            widthDp = 390.0,
            heightDp = 844.0,
            maxZoom = 9.5,
        )
        assertEquals(point, camera.center)
        assertEquals(9.5, camera.zoom, 1e-9)
    }

    @Test
    fun `multi point bounds shift center south when bottom inset is larger than top`() {
        val coords = listOf(
            LatLng(latitude = 39.9, longitude = 116.4),
            LatLng(latitude = 31.2, longitude = 121.5),
        )
        val balanced = MapboxCameraMath.fittedCamera(
            coords = coords,
            widthDp = 400.0,
            heightDp = 800.0,
            topInsetDp = 100.0,
            bottomInsetDp = 100.0,
        )
        val withSheet = MapboxCameraMath.fittedCamera(
            coords = coords,
            widthDp = 400.0,
            heightDp = 800.0,
            topInsetDp = 100.0,
            bottomInsetDp = 320.0,
        )
        assertEquals((116.4 + 121.5) / 2.0, balanced.center.longitude, 1e-6)
        assertTrue(withSheet.center.latitude < balanced.center.latitude)
        assertTrue(withSheet.zoom <= balanced.zoom)
    }

    @Test
    fun `mercatorY and inverseMercatorY roundtrip accurately`() {
        for (lat in listOf(-60.0, -23.5, 0.0, 35.0, 66.5)) {
            val y = MapboxCameraMath.mercatorY(lat)
            assertEquals(lat, MapboxCameraMath.inverseMercatorY(y), 1e-6)
        }
    }
}
