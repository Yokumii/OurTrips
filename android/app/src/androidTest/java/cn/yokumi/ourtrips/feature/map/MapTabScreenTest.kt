package cn.yokumi.ourtrips.feature.map

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.testing.UiSamples
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 地图 Tab 外壳的三种状态：加载中、加载失败可重试、就绪后展示真实摘要。 */
@RunWith(AndroidJUnit4::class)
class MapTabScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun showsLoadingWhileTheSnapshotIsMissing() {
        composeRule.setContent {
            OurTripsTheme {
                MapTabScreen(space = ActiveSpaceState(), indexes = null, onRetry = {})
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.main_loading_space)).assertIsDisplayed()
    }

    @Test
    fun showsTheErrorWithARetryActionWhenLoadingFailed() {
        var retried = false
        composeRule.setContent {
            OurTripsTheme {
                MapTabScreen(
                    space = ActiveSpaceState(
                        loadError = AppMessage.Resource(R.string.error_network, "timeout"),
                    ),
                    indexes = null,
                    onRetry = { retried = true },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.main_retry)).performClick()
        composeRule.runOnIdle { assertTrue(retried) }
    }

    @Test
    fun showsTheLiveSummaryOnceTheSnapshotIsReady() {
        val snapshot = UiSamples.snapshot(placeCount = 12, tripCount = 3)
        composeRule.setContent {
            OurTripsTheme {
                MapTabScreen(
                    space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
                    indexes = SnapshotIndexes(snapshot),
                    onRetry = {},
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.map_tab_summary, 12, 3)).assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.tab_map))[0].assertIsDisplayed()
    }
}
