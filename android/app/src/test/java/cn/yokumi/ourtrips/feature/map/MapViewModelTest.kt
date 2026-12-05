@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package cn.yokumi.ourtrips.feature.map

import cn.yokumi.ourtrips.core.data.preferences.MapLightOption
import cn.yokumi.ourtrips.core.data.preferences.MapProjectionOption
import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.data.preferences.MapStyleOption
import cn.yokumi.ourtrips.core.geo.CityRegionsStore
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.state.AppMessages
import cn.yokumi.ourtrips.core.testing.FakeMapSettingsStore
import cn.yokumi.ourtrips.core.testing.Fixtures
import cn.yokumi.ourtrips.core.testing.stateHarness
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 地图 ViewModel：响应式观察空间快照与年份筛选，自动更新雾效统计与设置。 */
class MapViewModelTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    private val sampleCitiesJson = """
        {"type":"FeatureCollection","features":[
            {"type":"Feature",
             "properties":{"id":"130100","name":"石家庄市","cx":114.49,"cy":38.096},
             "geometry":{"type":"Polygon","coordinates":[[
                 [113.8,38.4],[114.9,38.4],[114.9,37.7],[113.8,37.7],[113.8,38.4]
             ]]}},
            {"type":"Feature",
             "properties":{"id":"460100","name":"海口市","cx":110.35,"cy":20.0},
             "geometry":{"type":"Polygon","coordinates":[[
                 [110.1,20.1],[110.6,20.1],[110.6,19.8],[110.1,19.8],[110.1,20.1]
             ]]}}
        ]}
    """.trimIndent()

    private fun place(id: String, lat: Double, lng: Double) = PlaceDTO(
        id = id,
        spaceId = "spc",
        name = id,
        latitude = lat,
        longitude = lng,
        kind = "city",
        province = "",
        city = "",
        district = "",
        note = "",
        createdBy = "usr",
        updatedAt = "2026-01-01T00:00:00Z",
    )

    private fun moment(id: String, placeId: String, dateKey: String) = MomentDTO(
        id = id,
        spaceId = "spc",
        tripId = null,
        placeId = placeId,
        authorId = "usr",
        authorName = "U",
        authorAvatarColor = "#3b82f6",
        kind = MomentKind.MOMENT,
        occurredAt = "${dateKey}T10:00:00Z",
        dateKey = dateKey,
        text = "",
        media = emptyList(),
        createdAt = dateKey,
        updatedAt = dateKey,
    )

    private fun trip(id: String, startDate: String, endDate: String, placeIds: List<String>) = TripDTO(
        id = id,
        spaceId = "spc",
        slug = id,
        title = id,
        startDate = startDate,
        endDate = endDate,
        description = "",
        color = null,
        straightLegs = emptyList(),
        waypoints = emptyList(),
        createdBy = "usr",
        dayCount = 3,
        placeIds = placeIds,
        momentIds = emptyList(),
        photoCount = 0,
        drivingKm = 0.0,
        totalKm = 0.0,
        segments = emptyList(),
    )

    @Test
    fun `reactively computes fog from active space snapshot and year selection`() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val harness = stateHarness(tempDir.newFolder())
                val shijiazhuang = place("p-sjz", lat = 38.09, lng = 114.49)
                val haikou = place("p-hk", lat = 20.0, lng = 110.35)
                harness.api.onSnapshot = { slug ->
                    Fixtures.snapshot(slug).copy(
                        places = listOf(shijiazhuang, haikou),
                        moments = listOf(
                            moment("m1", "p-sjz", "2025-05-01"),
                            moment("m2", "p-sjz", "2025-05-02"),
                        ),
                        trips = listOf(trip("t1", "2025-12-30", "2026-01-02", listOf("p-hk"))),
                    )
                }
                val citiesStore = CityRegionsStore.forTesting(io = dispatcher) { sampleCitiesJson }
                val settingsStore = FakeMapSettingsStore()
                val viewModel = MapViewModel(
                    activeSpaceStore = harness.activeSpaceStore,
                    cityRegionsStore = citiesStore,
                    mapSettingsStore = settingsStore,
                    appMessages = AppMessages(),
                    defaultDispatcher = dispatcher,
                )

                backgroundScope.launch { viewModel.fogResult.collect() }
                advanceUntilIdle()
                assertNull(viewModel.fogResult.value)
                assertEquals(2, viewModel.cities.value.size)

                // 激活空间后自动算出全部年份的雾效：石家庄权重 2（两时刻），海口权重 1（保底）。
                harness.activeSpaceStore.activateSpace(slug = "a", userId = Fixtures.userId)
                advanceUntilIdle()

                val allYears = viewModel.fogResult.value
                assertEquals(2, allYears?.citiesCount)
                assertEquals(2, allYears?.weights?.get("130100"))
                assertEquals(1, allYears?.weights?.get("460100"))

                // 筛选 2026 年：仅跨年旅程覆盖海口，石家庄的 2025 时刻被排除。
                viewModel.setYear(2026)
                advanceUntilIdle()

                val only2026 = viewModel.fogResult.value
                assertEquals(1, only2026?.citiesCount)
                assertEquals(mapOf("460100" to 1), only2026?.weights)

                // 清空空间后雾效回到 null。
                harness.activeSpaceStore.clear()
                advanceUntilIdle()
                assertNull(viewModel.fogResult.value)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `settings toggles update the settings flow`() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val harness = stateHarness(tempDir.newFolder())
                val citiesStore = CityRegionsStore.forTesting(io = dispatcher) { sampleCitiesJson }
                val settingsStore = FakeMapSettingsStore()
                val viewModel = MapViewModel(
                    activeSpaceStore = harness.activeSpaceStore,
                    cityRegionsStore = citiesStore,
                    mapSettingsStore = settingsStore,
                    appMessages = AppMessages(),
                    defaultDispatcher = dispatcher,
                )

                viewModel.setShowRoutes(false)
                viewModel.setShowFog(true)
                viewModel.setStyle(MapStyleOption.FADED)
                viewModel.setLight(MapLightOption.DUSK)
                viewModel.setProjection(MapProjectionOption.MERCATOR)
                viewModel.setAutoTilt(false)
                advanceUntilIdle()

                assertFalse(viewModel.settings.value.showRoutes)
                assertTrue(viewModel.settings.value.showFog)
                assertEquals(MapStyleOption.FADED, viewModel.settings.value.style)
                assertEquals(MapLightOption.DUSK, viewModel.settings.value.light)
                assertEquals(MapProjectionOption.MERCATOR, viewModel.settings.value.projection)
                assertFalse(viewModel.settings.value.autoTilt)

                viewModel.resetSettings()
                advanceUntilIdle()
                assertEquals(MapSettings.Default, viewModel.settings.value)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
