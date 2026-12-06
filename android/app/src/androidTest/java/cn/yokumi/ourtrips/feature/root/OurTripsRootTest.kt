package cn.yokumi.ourtrips.feature.root

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SessionState
import cn.yokumi.ourtrips.feature.auth.AuthScreen
import cn.yokumi.ourtrips.feature.map.MapTabBindings
import cn.yokumi.ourtrips.testing.UiSamples
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 根导航由会话状态驱动：验证闪屏、登录页、主界面之间的切换。
 * 测试环境没有 Hilt 宿主，登录页与主界面通过内容槽传入替身。
 */
@RunWith(AndroidJUnit4::class)
class OurTripsRootTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Composable
    private fun fakeAuthContent(session: SessionState) {
        AuthScreen(
            session = session,
            isSubmitting = false,
            error = null,
            onLogin = { _, _ -> },
        )
    }

    @Composable
    private fun fakeMainShellContent(session: SessionState, space: ActiveSpaceState = ActiveSpaceState()) {
        MainShell(
            session = session,
            space = space,
            onLogout = {},
            onRetrySpace = {},
            onSwitchSpace = {},
            mapTab = MapTabBindings(),
        )
    }

    private fun setContent(session: SessionState) {
        composeRule.setContent {
            OurTripsTheme {
                OurTripsRoot(
                    sessionState = session,
                    spaceState = ActiveSpaceState(),
                    sessionRevision = 0,
                    messages = emptyFlow(),
                    onRetrySpace = {},
                    onLogout = {},
                    onSwitchSpace = {},
                    authContent = { fakeAuthContent(session) },
                    mainShellContent = { fakeMainShellContent(session) },
                )
            }
        }
    }

    @Test
    fun bootingShowsTheLaunchScreen() {
        setContent(SessionState(isBooting = true))

        composeRule.onNodeWithText(context.getString(R.string.app_name)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.launch_syncing)).assertIsDisplayed()
    }

    @Test
    fun launchScreenShowsBrandTaglineBeforeSyncCaption() {
        composeRule.setContent {
            OurTripsTheme {
                LaunchScreen(showSyncCaption = false)
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.app_name)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.launch_tagline)).assertIsDisplayed()
    }

    @Test
    fun aSignedOutSessionShowsTheAuthScreen() {
        setContent(SessionState(isBooting = false))

        composeRule.onNodeWithText(context.getString(R.string.auth_login_button)).assertIsDisplayed()
    }

    @Test
    fun anAuthenticatedSessionShowsTheMainShell() {
        setContent(
            SessionState(
                isBooting = false,
                user = UiSamples.user(),
                spaces = listOf(UiSamples.space()),
            ),
        )

        // 切换阶段时导航还在播放过渡动画，等主外壳真正出现在树里再断言。
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(context.getString(R.string.tab_map))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.onAllNodesWithText(context.getString(R.string.tab_map))[0].assertIsDisplayed()
    }

    @Test
    fun signingOutNavigatesBackToTheAuthScreen() {
        val session = mutableStateOf(
            SessionState(isBooting = false, user = UiSamples.user(), spaces = listOf(UiSamples.space())),
        )
        composeRule.setContent {
            OurTripsTheme {
                OurTripsRoot(
                    sessionState = session.value,
                    spaceState = ActiveSpaceState(),
                    sessionRevision = 0,
                    messages = emptyFlow(),
                    onRetrySpace = {},
                    onLogout = {},
                    onSwitchSpace = {},
                    authContent = { fakeAuthContent(session.value) },
                    mainShellContent = { fakeMainShellContent(session.value) },
                )
            }
        }
        composeRule.onAllNodesWithText(context.getString(R.string.tab_map))[0].assertIsDisplayed()

        session.value = SessionState(isBooting = false)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(context.getString(R.string.auth_login_button))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }

        composeRule.onNodeWithText(context.getString(R.string.auth_login_button)).assertIsDisplayed()
    }

    @Test
    fun switchingSpaceRevisionResetsTripDetailBackToNewSpaceMap() {
        val snapshotA = UiSamples.snapshot(slug = "trip-a", spaceName = "空间 A", placeCount = 2, tripCount = 2)
        val snapshotB = UiSamples.snapshot(slug = "trip-b", spaceName = "空间 B", placeCount = 2, tripCount = 1)
        val session = SessionState(
            isBooting = false,
            user = UiSamples.user(),
            spaces = listOf(snapshotA.space, snapshotB.space),
        )
        val activeSpace = mutableStateOf(ActiveSpaceState(slug = snapshotA.space.slug, snapshot = snapshotA))
        val revision = mutableIntStateOf(0)
        val tripsLabel = context.getString(R.string.tab_trips)
        val backLabel = context.getString(R.string.trips_detail_back)

        composeRule.setContent {
            OurTripsTheme {
                OurTripsRoot(
                    sessionState = session,
                    spaceState = activeSpace.value,
                    sessionRevision = revision.intValue,
                    messages = emptyFlow(),
                    onRetrySpace = {},
                    onLogout = {},
                    onSwitchSpace = {},
                    authContent = { fakeAuthContent(session) },
                    mainShellContent = { fakeMainShellContent(session, activeSpace.value) },
                )
            }
        }

        // 进入空间 A 的旅程详情页。
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(tripsLabel).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(tripsLabel).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("旅程 1").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("旅程 1").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithContentDescription(backLabel).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription(backLabel).assertIsDisplayed()

        // 切换空间并递增代序，MainRoute 重建后应退出详情页并回到新空间的地图 Tab。
        activeSpace.value = ActiveSpaceState(slug = snapshotB.space.slug, snapshot = snapshotB)
        revision.intValue = 1
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("空间 B").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithContentDescription(backLabel).assertDoesNotExist()
        composeRule.onAllNodesWithText("空间 B")[0].assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.map_year_all)).assertIsDisplayed()
    }
}
