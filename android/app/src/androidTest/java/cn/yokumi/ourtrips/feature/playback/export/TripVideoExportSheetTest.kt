package cn.yokumi.ourtrips.feature.playback.export

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yokumi.ourtrips.core.data.preferences.VideoExportAspectRatio
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.model.TripDTO
import java.io.File
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 三段式视频导出面板 Compose UI 插桩测试（无 Hilt 依赖，纯参数驱动）。 */
@RunWith(AndroidJUnit4::class)
class TripVideoExportSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleTrip(): TripDTO = TripDTO(
        id = "trp_1",
        spaceId = "spc_1",
        slug = "hz-sh",
        title = "杭沪双城记",
        startDate = "2026-05-01",
        endDate = "2026-05-02",
        description = "",
        color = "#e11d48",
        straightLegs = emptyList(),
        waypoints = emptyList(),
        createdBy = "usr_1",
        dayCount = 2,
        placeIds = listOf("plc_1"),
        momentIds = listOf("mom_1"),
        photoCount = 1,
        drivingKm = 180.0,
        totalKm = 180.0,
        segments = emptyList(),
    )

    @Test
    fun setupStage_togglesAspectRatioAndSafeAreaVisibility() {
        var state by mutableStateOf(TripVideoExportUiState())
        var started = false

        composeRule.setContent {
            OurTripsTheme {
                TripVideoExportSheetContent(
                    trip = sampleTrip(),
                    uiState = state,
                    previewPlan = null,
                    tripAccent = Color(0xFFE11D48),
                    isMapDark = false,
                    hasMapboxToken = true,
                    locale = Locale.SIMPLIFIED_CHINESE,
                    onUpdateConfig = { transform -> state = state.copy(config = transform(state.config)) },
                    onStartExport = { started = true },
                    onCancelExport = {},
                    onDismiss = {},
                    onSaveToGallery = {},
                    onShareVideo = {},
                    onCopyChapters = {},
                    onReconfigure = {},
                )
            }
        }

        // 默认竖屏：显示短视频安全区开关
        composeRule.onNodeWithTag("videoExport.safeAreaToggle").performScrollTo().assertIsDisplayed()

        // 切换横屏：安全区开关隐藏
        composeRule.onNodeWithTag("videoExport.ratio.landscape").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(VideoExportAspectRatio.LANDSCAPE, state.config.aspectRatio)
        composeRule.onNodeWithTag("videoExport.safeAreaToggle").assertDoesNotExist()

        // 切换 3D Flyover 开关
        composeRule.onNodeWithTag("videoExport.flyoverToggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(state.config.flyover)
        assertTrue(!started)
    }

    @Test
    fun renderingStage_displaysProgressAndTriggersCancel() {
        var cancelled = false
        val renderingState = TripVideoExportUiState(
            stage = TripVideoExportStage.Rendering(
                TripVideoExportProgress(
                    phase = TripVideoExportPhase.Rendering(frame = 45, totalFrames = 90),
                    fraction = 0.56,
                ),
            ),
        )

        composeRule.setContent {
            OurTripsTheme {
                TripVideoExportSheetContent(
                    trip = sampleTrip(),
                    uiState = renderingState,
                    previewPlan = null,
                    tripAccent = Color(0xFFE11D48),
                    isMapDark = false,
                    hasMapboxToken = false,
                    locale = Locale.SIMPLIFIED_CHINESE,
                    onUpdateConfig = {},
                    onStartExport = {},
                    onCancelExport = { cancelled = true },
                    onDismiss = {},
                    onSaveToGallery = {},
                    onShareVideo = {},
                    onCopyChapters = {},
                    onReconfigure = {},
                )
            }
        }

        composeRule.onNodeWithTag("videoExport.cancelButton").performScrollTo().performClick()
        assertTrue(cancelled)
    }

    @Test
    fun completedStage_triggersSaveShareAndCopyChapters() {
        var saved = false
        var shared = false
        var copiedText = ""
        val result = TripVideoExportResult(
            outputFile = File("nonexistent.mp4"),
            width = 1080,
            height = 1920,
            durationSeconds = 18.0,
            fileSizeBytes = 12_500_000L,
            chapters = listOf(
                TripVideoChapter(id = "intro", seconds = 0, title = "杭沪双城记"),
                TripVideoChapter(id = "day-1", seconds = 3, title = "第 1 天 · 5 月 1 日"),
            ),
            tripTitle = "杭沪双城记",
            basemapTier = BasemapTier.MAPBOX_3D_SNAPSHOT,
            used3DFlyover = true,
        )

        composeRule.setContent {
            OurTripsTheme {
                TripVideoExportSheetContent(
                    trip = sampleTrip(),
                    uiState = TripVideoExportUiState(stage = TripVideoExportStage.Completed(result)),
                    previewPlan = null,
                    tripAccent = Color(0xFFE11D48),
                    isMapDark = false,
                    hasMapboxToken = true,
                    locale = Locale.SIMPLIFIED_CHINESE,
                    onUpdateConfig = {},
                    onStartExport = {},
                    onCancelExport = {},
                    onDismiss = {},
                    onSaveToGallery = { saved = true },
                    onShareVideo = { shared = true },
                    onCopyChapters = { copiedText = it },
                    onReconfigure = {},
                )
            }
        }

        composeRule.onNodeWithTag("videoExport.resultPreview").assertIsDisplayed()
        composeRule.onNodeWithTag("videoExport.saveToGalleryButton").performScrollTo().performClick()
        composeRule.onNodeWithTag("videoExport.shareButton").performScrollTo().performClick()
        composeRule.onNodeWithTag("videoExport.copyChaptersButton").performScrollTo().performClick()

        assertTrue(saved)
        assertTrue(shared)
        assertTrue(copiedText.contains("00:00 杭沪双城记"))
        assertTrue(copiedText.contains("00:03 第 1 天 · 5 月 1 日"))
    }
}
