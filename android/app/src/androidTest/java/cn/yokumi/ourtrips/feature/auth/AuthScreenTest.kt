package cn.yokumi.ourtrips.feature.auth

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.state.SessionState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 登录表单：字段校验与提交回调。 */
@RunWith(AndroidJUnit4::class)
class AuthScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun theSubmitButtonEnablesOnceEmailAndPasswordAreFilled() {
        composeRule.setContent {
            OurTripsTheme {
                AuthScreen(
                    session = SessionState(isBooting = false),
                    isSubmitting = false,
                    error = null,
                    onLogin = { _, _ -> },
                )
            }
        }

        composeRule.onNodeWithTag("auth.submit").assertIsNotEnabled()
        composeRule.onNodeWithTag("auth.email").performTextInput("user@example.com")
        composeRule.onNodeWithTag("auth.password").performTextInput("secret")
        composeRule.onNodeWithTag("auth.submit").assertIsEnabled()
    }

    @Test
    fun tappingSubmitInvokesLoginWithTheEnteredCredentials() {
        var received: Pair<String, String>? = null
        composeRule.setContent {
            OurTripsTheme {
                AuthScreen(
                    session = SessionState(isBooting = false),
                    isSubmitting = false,
                    error = null,
                    onLogin = { email, password -> received = email to password },
                )
            }
        }
        composeRule.onNodeWithTag("auth.email").performTextInput("user@example.com")
        composeRule.onNodeWithTag("auth.password").performTextInput("secret")

        composeRule.onNodeWithTag("auth.submit").performClick()
        composeRule.runOnIdle { assertEquals("user@example.com" to "secret", received) }
    }
}
