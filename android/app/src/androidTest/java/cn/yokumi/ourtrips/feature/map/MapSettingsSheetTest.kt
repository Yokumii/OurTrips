package cn.yokumi.ourtrips.feature.map

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.data.preferences.MapLightOption
import cn.yokumi.ourtrips.core.data.preferences.MapProjectionOption
import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.data.preferences.MapStyleOption
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.geo.FogOfWarResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 地图设置抽屉仪器测试：离线降级提示、样式/光照/投影切换、迷雾统计、恢复默认与截图按钮状态。 */
@RunWith(AndroidJUnit4::class)
class MapSettingsSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun offlineFallbackShowsNoticeAndHidesMapboxAttribution() {
        composeRule.setContent {
            OurTripsTheme {
                MapSettingsSheetContent(
                    settings = MapSettings.Default,
                    useMapboxEngine = false,
                    fogResult = null,
                    telemetryEnabled = false,
                    onTelemetryChange = {},
                    onUpdateSettings = {},
                    onResetSettings = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.map_settings_fallback_notice)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.map_settings_section_attribution)).assertDoesNotExist()
        composeRule.onNodeWithTag("mapSettings.resetButton").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun mapboxModeUpdatesStyleLightProjectionAndTriggersResetAndScreenshot() {
        var current = MapSettings.Default
        var resetCalled = false
        var screenshotCalled = false
        var dismissed = false

        composeRule.setContent {
            OurTripsTheme {
                MapSettingsSheetContent(
                    settings = current.copy(style = MapStyleOption.FADED, showFog = true),
                    useMapboxEngine = true,
                    fogResult = FogOfWarResult(
                        citiesCount = 12,
                        provincesCount = 5,
                        weights = mapOf("330100" to 4),
                        topCities = listOf(FogOfWarResult.TopCity(id = "330100", name = "杭州", count = 4)),
                    ),
                    telemetryEnabled = true,
                    onTelemetryChange = {},
                    onUpdateSettings = { transform -> current = transform(current) },
                    onResetSettings = { resetCalled = true },
                    onDismiss = { dismissed = true },
                    onRequestScreenshot = { screenshotCalled = true },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.map_style_classic)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.map_light_night)).performScrollTo().performClick()
        composeRule.onNodeWithText(context.getString(R.string.map_projection_mercator)).performScrollTo().performClick()

        composeRule.onNodeWithText(context.getString(R.string.map_fog_stats, 5, 12))
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag("mapSettings.resetButton").performScrollTo().assertIsEnabled().performClick()
        composeRule.onNodeWithTag("mapSettings.screenshotButton").performScrollTo().assertIsEnabled().performClick()
        composeRule.onNodeWithText(context.getString(R.string.map_settings_done)).performScrollTo().performClick()

        composeRule.runOnIdle {
            assertEquals(MapStyleOption.CLASSIC, current.style)
            assertEquals(MapLightOption.NIGHT, current.light)
            assertEquals(MapProjectionOption.MERCATOR, current.projection)
            assertTrue(resetCalled)
            assertTrue(screenshotCalled)
            assertTrue(dismissed)
        }
    }

    @Test
    fun classicStyleShowsStandardFeatureNotesAndDisablesScreenshotWhileCapturing() {
        composeRule.setContent {
            OurTripsTheme {
                MapSettingsSheetContent(
                    settings = MapSettings.Default.copy(style = MapStyleOption.CLASSIC),
                    useMapboxEngine = true,
                    fogResult = null,
                    telemetryEnabled = false,
                    onTelemetryChange = {},
                    onUpdateSettings = {},
                    onResetSettings = {},
                    onDismiss = {},
                    isCapturingScreenshot = true,
                    onRequestScreenshot = {},
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.map_settings_classic_no_light))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("mapSettings.screenshotButton")
            .performScrollTo()
            .assertIsNotEnabled()
    }
}
