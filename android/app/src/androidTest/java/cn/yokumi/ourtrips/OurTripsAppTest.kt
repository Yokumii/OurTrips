package cn.yokumi.ourtrips

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.feature.root.OurTripsApp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OurTripsAppTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun appNameIsDisplayed() {
        val appName = InstrumentationRegistry.getInstrumentation()
            .targetContext
            .getString(R.string.app_name)

        composeRule.setContent {
            OurTripsTheme {
                OurTripsApp()
            }
        }

        composeRule.onNodeWithText(appName).assertIsDisplayed()
    }
}
