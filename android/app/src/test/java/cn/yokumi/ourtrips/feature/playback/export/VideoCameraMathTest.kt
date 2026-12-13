package cn.yokumi.ourtrips.feature.playback.export

import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.geo.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3D 透视与墨卡托视频相机数学单元测试。 */
class VideoCameraMathTest {

    @Test
    fun `mercator forward and inverse roundtrip preserves coordinates`() {
        val sample = LatLng(latitude = 30.2587, longitude = 120.1510)
        val cam = VideoCamera(
            centerX = VideoCamera.mercatorX(sample.longitude),
            centerY = VideoCamera.mercatorY(sample.latitude),
            zoom = 8.0,
            pitch = 0.0,
            bearing = 0.0,
            anchorX = 540.0,
            anchorY = 960.0,
        )
        val decoded = cam.coordinate
        assertEquals(sample.latitude, decoded.latitude, 1e-5)
        assertEquals(sample.longitude, decoded.longitude, 1e-5)
    }

    @Test
    fun `normalizeBearing and shortestAngleDelta handle wrap-around correctly`() {
        assertEquals(350.0, VideoCamera.normalizeBearing(-10.0), 1e-6)
        assertEquals(10.0, VideoCamera.normalizeBearing(370.0), 1e-6)
        assertEquals(20.0, VideoCamera.shortestAngleDelta(from = 350.0, to = 10.0), 1e-6)
        assertEquals(-20.0, VideoCamera.shortestAngleDelta(from = 10.0, to = 350.0), 1e-6)
    }

    @Test
    fun `overview computes bounded zoom for empty and multi-point routes`() {
        val rect = CanvasRect(left = 48.0, top = 108.0, width = 920.0, height = 1564.0)
        val emptyCam = VideoCamera.overview(points = emptyList(), mapRect = rect)
        assertEquals(rect.midX, emptyCam.anchorX, 1e-6)
        assertEquals(rect.midY, emptyCam.anchorY, 1e-6)
        assertEquals(0.0, emptyCam.pitch, 1e-6)

        val routeCam = VideoCamera.overview(
            points = listOf(LatLng(30.2587, 120.1510), LatLng(31.2400, 121.4900)),
            mapRect = rect,
        )
        assertTrue(routeCam.zoom in 2.2..11.0)
        assertEquals(0.0, routeCam.bearing, 1e-6)
    }

    @Test
    fun `follow applies 54-degree flyover pitch and heading or flat fallback`() {
        val rect = CanvasRect(left = 48.0, top = 238.0, width = 920.0, height = 656.0)
        val tip = LatLng(30.75, 120.80)
        val stretch = listOf(LatLng(30.2587, 120.1510), LatLng(31.2400, 121.4900))

        val flyoverCam = VideoCamera.follow(
            tip = tip,
            stretch = stretch,
            heading = 405.0,
            flyover = true,
            mapSettings = MapSettings.Default,
            use3DBasemap = true,
            mapRect = rect,
        )
        assertEquals(VideoCamera.FLYOVER_PITCH, flyoverCam.pitch, 1e-6)
        assertEquals(45.0, flyoverCam.bearing, 1e-6)
        assertTrue(flyoverCam.zoom <= VideoCamera.FLYOVER_MAX_ZOOM)

        val flatCam = VideoCamera.follow(
            tip = tip,
            stretch = stretch,
            heading = 120.0,
            flyover = false,
            mapSettings = MapSettings.Default,
            use3DBasemap = false,
            mapRect = rect,
        )
        assertEquals(0.0, flatCam.pitch, 1e-6)
        assertEquals(0.0, flatCam.bearing, 1e-6)
        assertTrue(flyoverCam.zoom >= flatCam.zoom)
    }

    @Test
    fun `projectWithClip maps center to anchor and clips points behind 3D near plane`() {
        val canvas = CanvasSize(width = 1080.0, height = 1920.0)
        val center = LatLng(30.2587, 120.1510)
        val cam = VideoCamera(
            centerX = VideoCamera.mercatorX(center.longitude),
            centerY = VideoCamera.mercatorY(center.latitude),
            zoom = 10.0,
            pitch = VideoCamera.FLYOVER_PITCH,
            bearing = 0.0,
            anchorX = 540.0,
            anchorY = 600.0,
        )

        val centerPt = cam.projectWithClip(center.latitude, center.longitude, canvas)
        assertNotNull(centerPt)
        assertEquals(540.0, centerPt!!.x, 1e-4)
        assertEquals(600.0, centerPt.y, 1e-4)

        // 位于相机后方很远处的点应被 3D 近平面裁剪返回 null
        val behindNearPlane = cam.projectRotatedOffset(rx = 0.0, ry = 5000.0, canvasSize = canvas)
        assertTrue(!behindNearPlane.visible)
        assertNull(cam.projectWithClip(lat = 10.0, lng = 120.1510, canvasSize = canvas))
    }

    @Test
    fun `stepTowards smoothly interpolates bearing across 0 degree seam`() {
        val start = VideoCamera(
            centerX = 0.5,
            centerY = 0.5,
            zoom = 6.0,
            pitch = 0.0,
            bearing = 350.0,
            anchorX = 540.0,
            anchorY = 960.0,
        )
        val target = start.copy(
            centerX = 0.6,
            zoom = 8.0,
            pitch = 54.0,
            bearing = 10.0,
        )
        val next = start.stepTowards(target, dtSec = 1.0 / 30.0)
        assertTrue(next.centerX > start.centerX && next.centerX < target.centerX)
        assertTrue(next.pitch > start.pitch && next.pitch < target.pitch)
        // 从 350° 顺时针越过 0° 趋近 10°，不会逆时针绕大圈
        assertTrue(next.bearing > 350.0 || next.bearing < 10.0)
    }
}
