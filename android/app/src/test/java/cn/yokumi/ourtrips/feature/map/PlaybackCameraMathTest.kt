package cn.yokumi.ourtrips.feature.map

import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.PlaybackCameraCommand
import cn.yokumi.ourtrips.core.model.PlaybackMapOverlay
import cn.yokumi.ourtrips.core.model.RouteMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mapbox 与离线矢量图逐站回放相机编排纯数学单元测试。 */
class PlaybackCameraMathTest {

    private fun overlay(command: PlaybackCameraCommand, bottomInsetDp: Float = 320f, isFlyover: Boolean = false) =
        PlaybackMapOverlay(
            tripId = "trp_1",
            tripColorHex = "#3b82f6",
            plannedRoute = listOf(LatLng(30.25, 120.15), LatLng(31.24, 121.49)),
            drawnRoute = listOf(LatLng(30.25, 120.15)),
            activeTip = LatLng(30.25, 120.15),
            activeMode = RouteMode.CAR,
            activeHeadingDegrees = 45.0,
            stopDots = emptyList(),
            activeStopLabel = null,
            cameraCommand = command,
            cameraCommandRevision = 1,
            slideChangeRevision = 1,
            bottomInsetHintDp = bottomInsetDp,
            isFlyover = isFlyover,
        )

    @Test
    fun `mapbox playback follow applies 54 deg pitch and heading in flyover mode`() {
        val tip = LatLng(30.75, 120.80)
        val stretch = listOf(LatLng(30.25, 120.15), LatLng(31.24, 121.49))
        val normal = MapboxCameraMath.playbackCamera(
            overlay = overlay(
                PlaybackCameraCommand.Follow(tip, stretch, headingDegrees = 48.0, flyover = false, snap = false),
            ),
            widthDp = 390.0,
            heightDp = 844.0,
            pitchForZoom = { 10.0 },
        )
        val flyover = MapboxCameraMath.playbackCamera(
            overlay = overlay(
                PlaybackCameraCommand.Follow(tip, stretch, headingDegrees = 48.0, flyover = true, snap = false),
                isFlyover = true,
            ),
            widthDp = 390.0,
            heightDp = 844.0,
            pitchForZoom = { 10.0 },
        )

        assertEquals(0.0, normal.bearing, 1e-6)
        assertEquals(10.0, normal.pitch, 1e-6)
        assertEquals(48.0, flyover.bearing, 1e-6)
        assertEquals(54.0, flyover.pitch, 1e-6)
        assertTrue(flyover.zoom >= normal.zoom)
        // 底部卡片让位使相机中心南移（纬度低于当前点）
        assertTrue(normal.center.latitude < tip.latitude)
    }

    @Test
    fun `vector projection playbackTransform frames overview and follow bounds`() {
        val bounds = MapBounds(west = 73.5, east = 135.0, south = 18.0, north = 53.5)
        val overviewTransform = MapProjection.playbackTransform(
            overlay = overlay(PlaybackCameraCommand.Overview(listOf(LatLng(30.25, 120.15), LatLng(31.24, 121.49)))),
            bounds = bounds,
            width = 1080f,
            height = 2200f,
            currentScale = 1f,
            topPadPx = 240f,
            bottomPadPx = 700f,
        )
        assertTrue(overviewTransform.scale in 0.85f..10.0f)

        val singleFollow = MapProjection.playbackTransform(
            overlay = overlay(
                PlaybackCameraCommand.Follow(
                    tip = LatLng(30.25, 120.15),
                    stretch = listOf(LatLng(30.25, 120.15)),
                    headingDegrees = 0.0,
                    flyover = false,
                    snap = false,
                ),
            ),
            bounds = bounds,
            width = 1080f,
            height = 2200f,
            currentScale = 1.5f,
            topPadPx = 240f,
            bottomPadPx = 700f,
        )
        assertTrue(singleFollow.scale >= 3.2f)
    }

    @Test
    fun `fitPlaybackBounds respects minFitHeightPx instead of minFitWidthPx`() {
        val bounds = MapBounds(west = 73.5, east = 135.0, south = 18.0, north = 53.5)
        val points = listOf(LatLng(30.0, 100.0), LatLng(35.0, 100.0))
        val paddingA = MapViewportPadding(minFitWidthPx = 120f, minFitHeightPx = 140f)
        val paddingB = MapViewportPadding(minFitWidthPx = 120f, minFitHeightPx = 400f)

        val transformA = MapProjection.fitPlaybackBounds(
            bounds = bounds,
            width = 1080f,
            height = 600f,
            points = points,
            topPadPx = 280f,
            bottomPadPx = 300f,
            currentScale = 1f,
            viewportPadding = paddingA,
        )
        val transformB = MapProjection.fitPlaybackBounds(
            bounds = bounds,
            width = 1080f,
            height = 600f,
            points = points,
            topPadPx = 280f,
            bottomPadPx = 300f,
            currentScale = 1f,
            viewportPadding = paddingB,
        )
        assertTrue(transformB.scale > transformA.scale)
    }
}
