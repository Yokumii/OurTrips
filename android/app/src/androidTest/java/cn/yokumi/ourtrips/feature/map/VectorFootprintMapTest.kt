package cn.yokumi.ourtrips.feature.map

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.geo.CityRegionsStore
import cn.yokumi.ourtrips.testing.UiSamples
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
        val cities = CityRegionsStore(context).cities()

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
                Box(modifier = androidx.compose.ui.Modifier.fillMaxSize()) {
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

        // 用与组件相同的投影复算 pin 的屏幕位置（含 dp 提升偏移），点击后应触发选择回调。
        val density = context.resources.displayMetrics.density
        val bounds = MapProjection.baseBounds(snapshot.places)
        val point = MapProjection.project(
            bounds,
            canvasSize.width.toFloat(),
            canvasSize.height.toFloat(),
            MapTransform(),
            place.longitude,
            place.latitude,
        )

        composeRule.onRoot().performTouchInput {
            click(androidx.compose.ui.geometry.Offset(point.x, point.y - 14f * density))
        }
        composeRule.waitUntil(5_000) { selectedPlaceId != null }

        assertEquals(place.id, selectedPlaceId)
    }
}
