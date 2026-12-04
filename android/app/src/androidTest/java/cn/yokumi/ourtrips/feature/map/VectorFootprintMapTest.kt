package cn.yokumi.ourtrips.feature.map

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.geo.CityRegionsStore
import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.core.model.RouteSegment
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.testing.UiSamples
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 矢量地图：设备上验证内置城市库加载与 Canvas 点击命中。 */
@RunWith(AndroidJUnit4::class)
class VectorFootprintMapTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun bundledCitiesLoadFromAssets() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cities = CityRegionsStore(context, Dispatchers.IO).cities()

        // 370 个地级市（部分被 fogged 跳过），解析结果应接近该数量。
        assertTrue("actual=${cities.size}", cities.size >= 350)
        assertTrue(cities.all { it.polygons.isNotEmpty() })
    }

    @Test
    fun tappingAPinInvokesThePlaceSelection() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val snapshot = UiSamples.snapshot(placeCount = 3)
        val place = snapshot.places.first()
        var selectedPlaceId: String? = null

        composeRule.setContent {
            OurTripsTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    VectorFootprintMap(
                        places = snapshot.places,
                        trips = snapshot.trips,
                        moments = snapshot.moments,
                        cities = emptyList(),
                        selectedYear = null,
                        availableYears = emptyList(),
                        showFog = false,
                        showRoutes = false,
                        fogWeights = emptyMap(),
                        selectedPlaceId = null,
                        selectedTripId = null,
                        cameraRequest = null,
                        onSelectPlace = { selectedPlaceId = it },
                        onSelectTrip = {},
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        // 地图画布占满根节点，直接读取根节点尺寸作为画布尺寸。
        composeRule.waitForIdle()
        val canvasSize = composeRule.onRoot().fetchSemanticsNode().size

        // 用与组件相同的投影复算 pin 的屏幕位置（含 dp 边距与提升偏移），点击后应触发选择回调。
        val density = context.resources.displayMetrics.density
        val bounds = MapProjection.baseBounds(snapshot.places)
        val point = MapProjection.project(
            bounds = bounds,
            width = canvasSize.width.toFloat(),
            height = canvasSize.height.toFloat(),
            transform = MapTransform(),
            lng = place.longitude,
            lat = place.latitude,
            paddingPx = MAP_CANVAS_PADDING_DP * density,
        )

        composeRule.onRoot().performTouchInput {
            click(Offset(point.x, point.y - PIN_LIFT_DP * density))
        }
        composeRule.waitUntil(5_000) { selectedPlaceId != null }

        assertEquals(place.id, selectedPlaceId)
    }

    @Test
    fun tappingARouteInSelectedYearInvokesTripSelection() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val segment = RouteSegment(
            fromPlaceId = "plc_bj",
            toPlaceId = "plc_cd",
            mode = RouteMode.CAR,
            straight = false,
            coordinates = listOf(listOf(116.4, 39.9), listOf(104.0, 30.6)),
            distanceKm = 1800.0,
            durationSec = 72000.0,
        )
        val trip = TripDTO(
            id = "trp_2026_route",
            spaceId = "spc_demo",
            slug = "route-2026",
            title = "京蓉自驾",
            startDate = "2026-05-01",
            endDate = "2026-05-05",
            description = "",
            color = null,
            straightLegs = emptyList(),
            waypoints = emptyList(),
            createdBy = "usr_test",
            dayCount = 5,
            placeIds = emptyList(),
            momentIds = emptyList(),
            photoCount = 0,
            drivingKm = 1800.0,
            totalKm = 1800.0,
            segments = listOf(segment),
        )
        var selectedTripId: String? = null

        composeRule.setContent {
            OurTripsTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    VectorFootprintMap(
                        places = emptyList(),
                        trips = listOf(trip),
                        moments = emptyList(),
                        cities = emptyList(),
                        selectedYear = 2026,
                        availableYears = listOf(2026),
                        showFog = false,
                        showRoutes = true,
                        fogWeights = emptyMap(),
                        selectedPlaceId = null,
                        selectedTripId = null,
                        cameraRequest = null,
                        onSelectPlace = {},
                        onSelectTrip = { selectedTripId = it },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val canvasSize = composeRule.onRoot().fetchSemanticsNode().size

        val density = context.resources.displayMetrics.density
        val paddingPx = MAP_CANVAS_PADDING_DP * density
        val bounds = MapProjection.baseBounds(emptyList())
        val start = MapProjection.project(
            bounds = bounds,
            width = canvasSize.width.toFloat(),
            height = canvasSize.height.toFloat(),
            transform = MapTransform(),
            lng = 116.4,
            lat = 39.9,
            paddingPx = paddingPx,
        )
        val end = MapProjection.project(
            bounds = bounds,
            width = canvasSize.width.toFloat(),
            height = canvasSize.height.toFloat(),
            transform = MapTransform(),
            lng = 104.0,
            lat = 30.6,
            paddingPx = paddingPx,
        )
        val midX = (start.x + end.x) / 2f
        val midY = (start.y + end.y) / 2f
        // 沿线段法向偏移 12dp（< 18dp 容差，高密度屏下大于旧的 18px 硬编码），验证密度换算生效。
        val dx = end.x - start.x
        val dy = end.y - start.y
        val len = hypot(dx, dy)
        val offsetPx = 12f * density
        val tapPoint = Offset(
            x = midX - (dy / len) * offsetPx,
            y = midY + (dx / len) * offsetPx,
        )

        composeRule.onRoot().performTouchInput {
            click(tapPoint)
        }
        composeRule.waitUntil(5_000) { selectedTripId != null }

        assertEquals(trip.id, selectedTripId)
    }
}
