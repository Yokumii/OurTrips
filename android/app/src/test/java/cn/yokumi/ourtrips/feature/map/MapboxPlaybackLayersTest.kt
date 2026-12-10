package cn.yokumi.ourtrips.feature.map

import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.PlaybackCameraCommand
import cn.yokumi.ourtrips.core.model.PlaybackCameraEvent
import cn.yokumi.ourtrips.core.model.PlaybackCameraTransition
import cn.yokumi.ourtrips.core.model.PlaybackMapOverlay
import cn.yokumi.ourtrips.core.model.PlaybackStopDot
import cn.yokumi.ourtrips.core.model.PlaybackStopDotState
import cn.yokumi.ourtrips.core.model.RouteMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mapbox 回放图层增量同步与 GeoJSON 构造单元测试。 */
class MapboxPlaybackLayersTest {

    private val plannedRoute = listOf(
        LatLng(31.23, 121.47),
        LatLng(30.27, 120.15),
        LatLng(32.06, 118.79),
    )

    private val initialDots = listOf(
        PlaybackStopDot(LatLng(31.23, 121.47), PlaybackStopDotState.VISITED),
        PlaybackStopDot(LatLng(30.27, 120.15), PlaybackStopDotState.UPCOMING),
    )

    private fun overlay(
        colorHex: String = "#3b82f6",
        planned: List<LatLng> = plannedRoute,
        drawn: List<LatLng> = listOf(LatLng(31.23, 121.47), LatLng(31.0, 121.0)),
        dots: List<PlaybackStopDot> = initialDots,
    ): PlaybackMapOverlay = PlaybackMapOverlay(
        tripColorHex = colorHex,
        plannedRoute = planned,
        drawnRoute = drawn,
        activeTip = drawn.lastOrNull(),
        activeMode = RouteMode.CAR,
        stopDots = dots,
        activeStopLabel = null,
        cameraEvent = PlaybackCameraEvent(
            revision = 1,
            command = PlaybackCameraCommand.Overview(planned),
            transition = PlaybackCameraTransition.SLIDE_CHANGE,
        ),
        bottomInsetHintDp = 240f,
    )

    @Test
    fun `driving frame with reused plannedRoute and stopDots only syncs drawn layer`() {
        val tracker = MapboxPlaybackLayerTracker()

        val firstPlan = tracker.diff(
            styleRevision = 1,
            overlay = overlay(),
            isMapDark = false,
            isStandard3D = true,
        )
        assertEquals(
            MapboxPlaybackSyncPlan(removeAll = false, syncPlanned = true, syncDrawn = true, syncStops = true),
            firstPlan,
        )

        // 行驶中仅 drawnRoute 推进，plannedRoute 与 stopDots 保持同一引用
        val drivingFrame = overlay(
            drawn = listOf(LatLng(31.23, 121.47), LatLng(30.8, 120.7)),
        )
        val drivingPlan = tracker.diff(
            styleRevision = 1,
            overlay = drivingFrame,
            isMapDark = false,
            isStandard3D = true,
        )
        assertEquals(
            MapboxPlaybackSyncPlan(removeAll = false, syncPlanned = false, syncDrawn = true, syncStops = false),
            drivingPlan,
        )
    }

    @Test
    fun `arrival updating stopDots skips plannedRoute and theme flip only syncs stops`() {
        val tracker = MapboxPlaybackLayerTracker()
        val firstOverlay = overlay()
        tracker.diff(styleRevision = 1, overlay = firstOverlay, isMapDark = false, isStandard3D = true)

        val arrivedDots = listOf(
            PlaybackStopDot(LatLng(31.23, 121.47), PlaybackStopDotState.VISITED),
            PlaybackStopDot(LatLng(30.27, 120.15), PlaybackStopDotState.CURRENT),
        )
        val arrivedOverlay = firstOverlay.copy(
            drawnRoute = listOf(LatLng(31.23, 121.47), LatLng(30.27, 120.15)),
            stopDots = arrivedDots,
        )
        val arrivalPlan = tracker.diff(
            styleRevision = 1,
            overlay = arrivedOverlay,
            isMapDark = false,
            isStandard3D = true,
        )
        assertFalse(arrivalPlan.syncPlanned)
        assertTrue(arrivalPlan.syncDrawn)
        assertTrue(arrivalPlan.syncStops)

        // 深浅主题切换只影响站点圆点底色/描边
        val darkPlan = tracker.diff(
            styleRevision = 1,
            overlay = arrivedOverlay,
            isMapDark = true,
            isStandard3D = true,
        )
        assertEquals(
            MapboxPlaybackSyncPlan(removeAll = false, syncPlanned = false, syncDrawn = false, syncStops = true),
            darkPlan,
        )
    }

    @Test
    fun `style reload, projection mode switch and stop cleanup behave deterministically`() {
        val tracker = MapboxPlaybackLayerTracker()
        val sample = overlay()
        tracker.diff(styleRevision = 1, overlay = sample, isMapDark = false, isStandard3D = true)

        // 样式重载时全量重建三个图层
        val styleReloadPlan = tracker.diff(
            styleRevision = 2,
            overlay = sample,
            isMapDark = false,
            isStandard3D = true,
        )
        assertEquals(
            MapboxPlaybackSyncPlan(removeAll = false, syncPlanned = true, syncDrawn = true, syncStops = true),
            styleReloadPlan,
        )

        // 3D/2D 样式切换影响 slot，全量重建
        val modeSwitchPlan = tracker.diff(
            styleRevision = 2,
            overlay = sample,
            isMapDark = false,
            isStandard3D = false,
        )
        assertEquals(
            MapboxPlaybackSyncPlan(removeAll = false, syncPlanned = true, syncDrawn = true, syncStops = true),
            modeSwitchPlan,
        )

        // 退出回放清理图层，后续重复 null 短路
        val clearPlan = tracker.diff(
            styleRevision = 2,
            overlay = null,
            isMapDark = false,
            isStandard3D = false,
        )
        assertEquals(MapboxPlaybackSyncPlan(removeAll = true), clearPlan)

        val idlePlan = tracker.diff(
            styleRevision = 2,
            overlay = null,
            isMapDark = false,
            isStandard3D = false,
        )
        assertEquals(MapboxPlaybackSyncPlan(removeAll = false), idlePlan)
    }

    @Test
    fun `geojson builders serialize lines and stop states`() {
        val emptyLine = buildPlaybackLineFeatureCollection(listOf(LatLng(31.23, 121.47)))
        assertTrue(emptyLine.features().orEmpty().isEmpty())

        val lineFc = buildPlaybackLineFeatureCollection(plannedRoute)
        assertEquals(1, lineFc.features().orEmpty().size)

        val stopsFc = buildPlaybackStopsFeatureCollection(initialDots)
        val features = stopsFc.features().orEmpty()
        assertEquals(2, features.size)
        assertEquals("visited", features[0].getStringProperty("state"))
        assertEquals("upcoming", features[1].getStringProperty("state"))
    }
}
