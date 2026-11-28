package cn.yokumi.ourtrips.feature.root

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.testing.UiSamples
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 顶栏用户菜单：头像首字母、账号信息与退出登录回调。 */
@RunWith(AndroidJUnit4::class)
class UserAvatarMenuTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val openMenu = hasContentDescription(context.getString(R.string.user_menu_open))

    @Test
    fun avatarShowsTheFirstLetterOfTheName() {
        composeRule.setContent {
            OurTripsTheme {
                UserAvatarMenu(user = UiSamples.user(), onLogout = {})
            }
        }

        composeRule.onNodeWithText("测").assertIsDisplayed()
    }

    @Test
    fun menuShowsTheAccountHeaderAndSignOut() {
        composeRule.setContent {
            OurTripsTheme {
                UserAvatarMenu(user = UiSamples.user(), onLogout = {})
            }
        }
        composeRule.onNode(openMenu).performClick()

        composeRule.onNodeWithText(context.getString(R.string.user_menu_account, "测试用户", "user@example.com"))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.main_sign_out)).assertIsDisplayed()
    }

    @Test
    fun tappingSignOutInvokesTheCallbackAndCloses() {
        var loggedOut = false
        composeRule.setContent {
            OurTripsTheme {
                UserAvatarMenu(user = UiSamples.user(), onLogout = { loggedOut = true })
            }
        }
        composeRule.onNode(openMenu).performClick()
        composeRule.onNodeWithText(context.getString(R.string.main_sign_out)).performClick()
        composeRule.waitUntil(5_000) { loggedOut }

        assertTrue(loggedOut)
        // 菜单已关闭：账号信息头不再显示。
        composeRule.onNode(hasText(context.getString(R.string.user_menu_account, "测试用户", "user@example.com")))
            .assertDoesNotExist()
    }
}
