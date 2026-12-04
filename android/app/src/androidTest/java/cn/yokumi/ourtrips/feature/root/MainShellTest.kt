package cn.yokumi.ourtrips.feature.root

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SessionState
import cn.yokumi.ourtrips.feature.map.MapTabBindings
import cn.yokumi.ourtrips.testing.UiSamples
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 主界面外壳：四个 Tab 的展示与切换。 */
@RunWith(AndroidJUnit4::class)
class MainShellTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun setReadyShell() {
        val snapshot = UiSamples.snapshot(placeCount = 12, tripCount = 3, momentCount = 26)
        composeRule.setContent {
            OurTripsTheme {
                MainShell(
                    session = SessionState(
                        isBooting = false,
                        user = UiSamples.user(),
                        spaces = listOf(snapshot.space),
                    ),
                    space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
                    onLogout = {},
                    onRetrySpace = {},
                    onSwitchSpace = {},
                    invite = null,
                    invitePreview = InvitePreviewUiState(),
                    existingSpace = null,
                    onDismissInvite = {},
                    onAcceptInvite = {},
                    onEnterExistingSpace = {},
                    mapTab = MapTabBindings(),
                )
            }
        }
    }

    @Test
    fun showsTheSpaceNameAndAllFourTabs() {
        setReadyShell()

        composeRule.onAllNodesWithText("trip-a")[0].assertIsDisplayed()
        for (label in listOf(R.string.tab_map, R.string.tab_trips, R.string.tab_calendar, R.string.tab_review)) {
            composeRule.onAllNodesWithText(context.getString(label))[0].assertIsDisplayed()
        }
    }

    @Test
    fun tappingATabShowsItsContent() {
        setReadyShell()
        val tripsSummary = context.getString(R.string.trips_summary, 3, 21)
        composeRule.onNodeWithText(tripsSummary).assertDoesNotExist()

        composeRule.onNodeWithText(context.getString(R.string.tab_trips)).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(tripsSummary).fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText(tripsSummary).assertIsDisplayed()
    }

    @Test
    fun switchingBackRestoresTheMapTab() {
        setReadyShell()
        val yearAllChip = context.getString(R.string.map_year_all)

        composeRule.onNodeWithText(context.getString(R.string.tab_review)).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(yearAllChip).fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText(context.getString(R.string.tab_map)).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(yearAllChip).fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText(yearAllChip).assertIsDisplayed()
    }

    @Test
    fun openingTripDetailHidesShellChromeAndBackReturnsToTrips() {
        setReadyShell()
        val tripsLabel = context.getString(R.string.tab_trips)
        val backLabel = context.getString(R.string.trips_detail_back)
        val tripsSummary = context.getString(R.string.trips_summary, 3, 21)

        composeRule.onNodeWithText(tripsLabel).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("旅程 1").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("旅程 1").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithContentDescription(backLabel).fetchSemanticsNodes().isNotEmpty()
        }

        // 详情页仅展示自身 TopAppBar，外层空间顶栏与底部导航栏均隐藏。
        composeRule.onNodeWithContentDescription(backLabel).assertIsDisplayed()
        composeRule.onAllNodesWithText("旅程 1")[0].assertIsDisplayed()
        composeRule.onNodeWithText("trip-a").assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.tab_map)).assertDoesNotExist()
        composeRule.onNodeWithText(tripsLabel).assertDoesNotExist()

        composeRule.onNodeWithContentDescription(backLabel).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(tripsSummary).fetchSemanticsNodes().isNotEmpty()
        }

        // 返回旅程列表后外层顶栏与底栏恢复，且旅程 Tab 保持选中。
        composeRule.onAllNodesWithText("trip-a")[0].assertIsDisplayed()
        composeRule.onNodeWithText(tripsLabel).assertIsDisplayed()
        composeRule.onNodeWithText(tripsLabel).assertIsSelected()
    }

    @Test
    fun switchingTabsAfterDetailPopPreservesTabBackStacks() {
        setReadyShell()
        val tripsLabel = context.getString(R.string.tab_trips)
        val mapLabel = context.getString(R.string.tab_map)
        val backLabel = context.getString(R.string.trips_detail_back)
        val tripsSummary = context.getString(R.string.trips_summary, 3, 21)
        val yearAllChip = context.getString(R.string.map_year_all)

        composeRule.onNodeWithText(tripsLabel).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("旅程 1").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("旅程 1").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithContentDescription(backLabel).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription(backLabel).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(tripsSummary).fetchSemanticsNodes().isNotEmpty()
        }

        // 切回地图 Tab 再切回旅程 Tab，返回栈仍停留在旅程列表且无残留详情页。
        composeRule.onNodeWithText(mapLabel).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(yearAllChip).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(tripsLabel).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(tripsSummary).fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithContentDescription(backLabel).assertDoesNotExist()
        composeRule.onNodeWithText(tripsSummary).assertIsDisplayed()
    }

    @Test
    fun openingTripDetailFromCalendarReturnsToCalendarTab() {
        setReadyShell()
        val calendarLabel = context.getString(R.string.tab_calendar)
        val gridLabel = context.getString(R.string.calendar_mode_grid)
        val backLabel = context.getString(R.string.trips_detail_back)
        val tripBanner = context.getString(R.string.calendar_day_trip, "旅程 1")

        composeRule.onNodeWithText(calendarLabel).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(gridLabel).fetchSemanticsNodes().isNotEmpty()
        }

        // UiSamples 的所有时刻落在 2026-01-02，且「旅程 1」区间为 2026-01-01..07。
        composeRule.onNodeWithTag("calendar.day.2026-01-02").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(tripBanner).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(tripBanner).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithContentDescription(backLabel).fetchSemanticsNodes().isNotEmpty()
        }

        // 详情页隐藏外层顶栏与底栏。
        composeRule.onNodeWithText("trip-a").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(backLabel).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(gridLabel).fetchSemanticsNodes().isNotEmpty()
        }

        // 返回后仍在日历 Tab 且底栏日历项保持选中。
        composeRule.onAllNodesWithText("trip-a")[0].assertIsDisplayed()
        composeRule.onNodeWithText(calendarLabel).assertIsSelected()
    }
}
