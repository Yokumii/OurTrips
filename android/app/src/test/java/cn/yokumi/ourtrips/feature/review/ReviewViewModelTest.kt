@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package cn.yokumi.ourtrips.feature.review

import cn.yokumi.ourtrips.core.geo.CityRegionsStore
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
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
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 回顾 ViewModel 单元测试：验证空间快照变化、年份切换、索引复用、非法年份单次复位与空间清空。 */
class ReviewViewModelTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    private val sampleCitiesJson = """
        {"type":"FeatureCollection","features":[
            {"type":"Feature",
             "properties":{"id":"330100","name":"杭州市","cx":120.15,"cy":30.28},
             "geometry":{"type":"Polygon","coordinates":[[
                 [119.8,30.5],[120.6,30.5],[120.6,29.9],[119.8,29.9],[119.8,30.5]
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
        city = "杭州市",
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
        text = "记录 $id",
        media = emptyList(),
        createdAt = dateKey,
        updatedAt = dateKey,
    )

    @Test
    fun `reactively recomputes review state across space load year switch and clear`() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val harness = stateHarness(tempDir.newFolder())
                val hz = place("p_hz", lat = 30.28, lng = 120.15)
                harness.api.onSnapshot = { slug ->
                    Fixtures.snapshot(slug).copy(
                        places = listOf(hz),
                        moments = listOf(
                            moment("m25", "p_hz", "2025-05-01"),
                            moment("m26a", "p_hz", "2026-04-01"),
                            moment("m26b", "p_hz", "2026-04-02"),
                        ),
                    )
                }
                val citiesStore = CityRegionsStore.forTesting(io = dispatcher) { sampleCitiesJson }
                var computeCount = 0
                val seenIndexes = mutableListOf<SnapshotIndexes>()
                val viewModel = ReviewViewModel.forTesting(
                    activeSpaceStore = harness.activeSpaceStore,
                    cityRegionsStore = citiesStore,
                    defaultDispatcher = dispatcher,
                    computeReview = { snapshot, indexes, cities, year ->
                        computeCount += 1
                        seenIndexes += indexes
                        ReviewModel.compute(snapshot, indexes, cities, year)
                    },
                )

                backgroundScope.launch { viewModel.reviewState.collect() }
                advanceUntilIdle()
                assertNull(viewModel.reviewState.value)
                assertEquals(1, viewModel.cities.value.size)
                assertEquals(0, computeCount)

                // 激活空间后默认处于「人生」模式，聚合全部年份与城市雾效。
                harness.activeSpaceStore.activateSpace(slug = "demo", userId = Fixtures.userId)
                advanceUntilIdle()

                val lifeState = viewModel.reviewState.value!!
                assertTrue(lifeState.isLife)
                assertTrue(lifeState.heroStats.contains(ReviewHeroStat.Moments(3)))
                assertEquals(1, lifeState.fogResult.citiesCount)
                assertEquals(listOf(2026, 2025), lifeState.availableYears)
                assertEquals(1, computeCount)

                // 切换到 2026 年，仅保留当年 2 条记录并生成 365 天墙与高光，且复用同一份 SnapshotIndexes。
                viewModel.setYear(2026)
                advanceUntilIdle()
                val yearState = viewModel.reviewState.value!!
                assertFalse(yearState.isLife)
                assertEquals(2026, yearState.selectedYear)
                assertTrue(yearState.heroStats.contains(ReviewHeroStat.Moments(2)))
                assertEquals(2026, yearState.yearMosaic?.year)
                assertTrue(yearState.highlightItems.isNotEmpty())
                assertEquals(2, computeCount)
                assertSame(seenIndexes[0], seenIndexes[1])

                // 切到不存在的年份时自动复位到「人生」模式，且仅触发一次重算。
                viewModel.setYear(2020)
                advanceUntilIdle()
                assertNull(viewModel.reviewState.value!!.selectedYear)
                assertTrue(viewModel.reviewState.value!!.isLife)
                assertEquals(3, computeCount)
                assertSame(seenIndexes[0], seenIndexes[2])

                // 已处于「人生」模式时再次请求非法年份不重复计算。
                viewModel.setYear(1999)
                advanceUntilIdle()
                assertEquals(3, computeCount)

                // 清空空间后状态归 null。
                harness.activeSpaceStore.clear()
                advanceUntilIdle()
                assertNull(viewModel.reviewState.value)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `invalid year requested before snapshot loads computes life state once`() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val harness = stateHarness(tempDir.newFolder())
                val hz = place("p_hz", lat = 30.28, lng = 120.15)
                harness.api.onSnapshot = { slug ->
                    Fixtures.snapshot(slug).copy(
                        places = listOf(hz),
                        moments = listOf(moment("m26a", "p_hz", "2026-04-01")),
                    )
                }
                val citiesStore = CityRegionsStore.forTesting(io = dispatcher) { sampleCitiesJson }
                var computeCount = 0
                val viewModel = ReviewViewModel.forTesting(
                    activeSpaceStore = harness.activeSpaceStore,
                    cityRegionsStore = citiesStore,
                    defaultDispatcher = dispatcher,
                    computeReview = { snapshot, indexes, cities, year ->
                        computeCount += 1
                        ReviewModel.compute(snapshot, indexes, cities, year)
                    },
                )

                backgroundScope.launch { viewModel.reviewState.collect() }
                advanceUntilIdle()
                viewModel.setYear(2020)

                harness.activeSpaceStore.activateSpace(slug = "demo", userId = Fixtures.userId)
                advanceUntilIdle()

                val state = viewModel.reviewState.value!!
                assertTrue(state.isLife)
                assertNull(state.selectedYear)
                assertEquals(1, computeCount)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
