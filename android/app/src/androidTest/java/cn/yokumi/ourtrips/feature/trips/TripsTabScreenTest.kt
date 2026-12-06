package cn.yokumi.ourtrips.feature.trips

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.testing.UiSamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 旅程 Tab 仪器测试：加载/错误/空态、年份分组与筛选、实时搜索、新建与同步路线按钮交互。 */
@RunWith(AndroidJUnit4::class)
class TripsTabScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun sampleSnapshot(): SpaceSnapshotDTO {
        val base = UiSamples.snapshot(placeCount = 2, tripCount = 0, momentCount = 0)
        val trip2026 = TripDTO(
            id = "trp_hangzhou",
            spaceId = base.space.id,
            slug = "hangzhou-2026",
            title = "杭州春茶行",
            startDate = "2026-04-02",
            endDate = "2026-04-05",
            description = "龙井村与西湖漫步",
            straightLegs = emptyList(),
            waypoints = emptyList(),
            createdBy = "usr_test",
            dayCount = 4,
            placeIds = listOf("plc_0", "plc_1"),
            momentIds = emptyList(),
            photoCount = 0,
            drivingKm = 180.0,
            totalKm = 240.0,
            segments = emptyList(),
        )
        val trip2025 = TripDTO(
            id = "trp_chengdu",
            spaceId = base.space.id,
            slug = "chengdu-2025",
            title = "成都冬日寻味",
            startDate = "2025-12-10",
            endDate = "2025-12-14",
            description = "火锅与熊猫基地",
            straightLegs = emptyList(),
            waypoints = emptyList(),
            createdBy = "usr_test",
            dayCount = 5,
            placeIds = listOf("plc_0"),
            momentIds = emptyList(),
            photoCount = 0,
            drivingKm = 0.0,
            totalKm = 120.0,
            segments = emptyList(),
        )
        return base.copy(trips = listOf(trip2026, trip2025))
    }

    @Test
    fun showsLoadingWhileSnapshotIsMissing() {
        composeRule.setContent {
            OurTripsTheme {
                TripsTabScreen(
                    space = ActiveSpaceState(),
                    indexes = null,
                    onOpenTrip = {},
                    onRefresh = {},
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.main_loading_space)).assertIsDisplayed()
    }

    @Test
    fun showsErrorWithRetryWhenLoadingFailed() {
        var retried = false
        composeRule.setContent {
            OurTripsTheme {
                TripsTabScreen(
                    space = ActiveSpaceState(
                        loadError = AppMessage.Resource(R.string.error_network, "timeout"),
                    ),
                    indexes = null,
                    onOpenTrip = {},
                    onRefresh = { retried = true },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.main_retry)).performClick()
        composeRule.runOnIdle { assertTrue(retried) }
    }

    @Test
    fun showsEmptyStateWhenSpaceHasNoTrips() {
        val emptySnapshot = UiSamples.snapshot(placeCount = 0, tripCount = 0, momentCount = 0)
        composeRule.setContent {
            OurTripsTheme {
                TripsTabScreen(
                    space = ActiveSpaceState(slug = emptySnapshot.space.slug, snapshot = emptySnapshot),
                    indexes = SnapshotIndexes(emptySnapshot),
                    onOpenTrip = {},
                    onRefresh = {},
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.trips_empty_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.trips_empty_body)).assertIsDisplayed()
    }

    @Test
    fun clickingTripCardOpensTripAndHeaderActionsInvokeCallbacks() {
        val snapshot = sampleSnapshot()
        var openedTripId: String? = null
        var created = false
        var synced = false

        composeRule.setContent {
            OurTripsTheme {
                TripsTabScreen(
                    space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
                    indexes = SnapshotIndexes(snapshot),
                    onOpenTrip = { openedTripId = it },
                    onRefresh = {},
                    onCreateTrip = { created = true },
                    onSyncRoutes = { synced = true },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.trips_summary_km, 2, 9, 360)).assertIsDisplayed()
        composeRule.onNodeWithText("杭州春茶行").assertIsDisplayed()
        composeRule.onNodeWithText("成都冬日寻味").assertIsDisplayed()

        composeRule.onNodeWithText(context.getString(R.string.trips_new_button)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.trips_sync_routes)).performClick()
        composeRule.onNodeWithText("杭州春茶行").performClick()

        composeRule.runOnIdle {
            assertTrue(created)
            assertTrue(synced)
            assertEquals("trp_hangzhou", openedTripId)
        }
    }

    @Test
    fun syncButtonIsDisabledWhileSyncingRoutes() {
        val snapshot = sampleSnapshot()
        composeRule.setContent {
            OurTripsTheme {
                TripsTabScreen(
                    space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
                    indexes = SnapshotIndexes(snapshot),
                    onOpenTrip = {},
                    onRefresh = {},
                    isSyncingRoutes = true,
                    onSyncRoutes = {},
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.trips_sync_routes)).assertIsNotEnabled()
    }

    @Test
    fun yearFilterAndSearchNarrowVisibleTrips() {
        val snapshot = sampleSnapshot()
        composeRule.setContent {
            OurTripsTheme {
                TripsTabScreen(
                    space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
                    indexes = SnapshotIndexes(snapshot),
                    onOpenTrip = {},
                    onRefresh = {},
                )
            }
        }

        // 年份胶囊与分组标题都会展示 "2025"，第一个节点位于顶部筛选条中。
        composeRule.onAllNodesWithText("2025")[0].performClick()
        composeRule.onNodeWithText("成都冬日寻味").assertIsDisplayed()
        composeRule.onNodeWithText("杭州春茶行").assertDoesNotExist()

        // 切回「全部」恢复两年旅程。
        composeRule.onNodeWithText(context.getString(R.string.map_year_all)).performClick()
        composeRule.onNodeWithText("杭州春茶行").assertIsDisplayed()

        // 搜索无匹配时展示空搜索提示。
        composeRule.onNode(hasSetTextAction()).performTextInput("不存在的目的地")
        composeRule.onNodeWithText(context.getString(R.string.trips_search_empty)).assertIsDisplayed()
    }
}
