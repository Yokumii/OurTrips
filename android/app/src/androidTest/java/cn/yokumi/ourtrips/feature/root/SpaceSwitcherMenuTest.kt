package cn.yokumi.ourtrips.feature.root

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.model.SpaceType
import cn.yokumi.ourtrips.testing.UiSamples
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 顶栏空间切换菜单：分组、当前项标识与切换回调。 */
@RunWith(AndroidJUnit4::class)
class SpaceSwitcherMenuTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val openSwitcher = hasContentDescription(context.getString(R.string.space_switcher_open))

    private fun setMenu(currentSlug: String, onSwitch: (String) -> Unit = {}) {
        val spaces = listOf(
            UiSamples.space(slug = "me-demo", name = "个人旅行"),
            UiSamples.space(slug = "org-demo", name = "家庭旅行团", type = SpaceType.ORGANIZATION, memberCount = 3),
        )
        composeRule.setContent {
            OurTripsTheme {
                SpaceSwitcherMenu(
                    currentSlug = currentSlug,
                    spaces = spaces,
                    onSwitchSpace = onSwitch,
                )
            }
        }
    }

    @Test
    fun triggerShowsTheCurrentSpaceName() {
        setMenu(currentSlug = "org-demo")

        composeRule.onAllNodesWithText("家庭旅行团")[0].assertIsDisplayed()
    }

    @Test
    fun menuGroupsSpacesAndMarksTheCurrentOne() {
        setMenu(currentSlug = "org-demo")

        composeRule.onNode(openSwitcher).performClick()

        composeRule.onNodeWithText(context.getString(R.string.space_switcher_personal_section)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.space_switcher_org_section)).assertIsDisplayed()
        composeRule.onNodeWithText("个人旅行").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.space_switcher_org_item, "家庭旅行团", 3)).assertIsDisplayed()
        // 当前空间的勾选标记：contentDescription 挂在 Popup 内的图标上，用描述匹配器断言。
        composeRule.onNode(hasContentDescription(context.getString(R.string.space_switcher_current)))
            .assertExists()
    }

    @Test
    fun tappingAnotherSpaceInvokesTheSwitchCallbackAndCloses() {
        var switchedTo: String? = null
        setMenu(currentSlug = "org-demo") { switchedTo = it }

        composeRule.onNode(openSwitcher).performClick()
        composeRule.onNodeWithText("个人旅行").performClick()
        composeRule.waitUntil(5_000) { switchedTo != null }

        assertEquals("me-demo", switchedTo)
        // 菜单已关闭：分组标题不再显示。
        composeRule.onNodeWithText(context.getString(R.string.space_switcher_personal_section))
            .assertDoesNotExist()
    }

    @Test
    fun emptyOrganizationSectionShowsTheHint() {
        val spaces = listOf(UiSamples.space(slug = "me-demo", name = "个人旅行"))
        composeRule.setContent {
            OurTripsTheme {
                SpaceSwitcherMenu(currentSlug = "me-demo", spaces = spaces, onSwitchSpace = {})
            }
        }
        composeRule.onNode(openSwitcher).performClick()

        composeRule.onNodeWithText(context.getString(R.string.space_switcher_no_orgs)).assertIsDisplayed()
    }
}
