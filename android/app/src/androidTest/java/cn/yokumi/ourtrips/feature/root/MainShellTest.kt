package cn.yokumi.ourtrips.feature.root

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SessionState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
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
        val tripsSummary = context.getString(R.string.trips_tab_summary, 3)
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
}
