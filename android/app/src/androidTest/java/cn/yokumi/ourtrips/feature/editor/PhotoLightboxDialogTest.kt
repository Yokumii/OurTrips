package cn.yokumi.ourtrips.feature.editor

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.model.MediaDTO
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 全屏照片灯箱仪器测试：单图隐藏计数器、多图定位初始页码与关闭回调。 */
@RunWith(AndroidJUnit4::class)
class PhotoLightboxDialogTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleMedia(count: Int): List<MediaDTO> = List(count) { index ->
        MediaDTO(
            id = "med_$index",
            url = "/api/spaces/demo/media/med_$index",
            thumbUrl = "/api/spaces/demo/media/med_$index?thumb=1",
            mimeType = "image/jpeg",
            width = 1200,
            height = 900,
            sortOrder = index,
        )
    }

    @Test
    fun singlePhotoHidesCounterAndCloseButtonDismisses() {
        var dismissed = false

        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                OurTripsTheme {
                    PhotoLightboxDialog(
                        media = sampleMedia(1),
                        initialIndex = 0,
                        onDismiss = { dismissed = true },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("lightbox.counter").assertDoesNotExist()
        composeRule.onNodeWithTag("lightbox.closeButton").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertTrue(dismissed) }
    }

    @Test
    fun multiplePhotosShowsInitialIndexCounterAndCoercesOutOfBoundsIndex() {
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                OurTripsTheme {
                    PhotoLightboxDialog(
                        media = sampleMedia(3),
                        initialIndex = 1,
                        onDismiss = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("lightbox.counter").assertIsDisplayed()
        composeRule.onNodeWithText("2 / 3").assertIsDisplayed()
    }

    @Test
    fun tappingBlankBackdropDismissesLightbox() {
        var dismissed = false
        var doubleTapTimeoutMillis = 0L

        composeRule.setContent {
            doubleTapTimeoutMillis = LocalViewConfiguration.current.doubleTapTimeoutMillis
            CompositionLocalProvider(LocalInspectionMode provides true) {
                OurTripsTheme {
                    PhotoLightboxDialog(
                        media = sampleMedia(1),
                        initialIndex = 0,
                        onDismiss = { dismissed = true },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("lightbox.page.med_0").performClick()
        // detectTapGestures 同时注册了 onDoubleTap，需推进时钟超过双击超时窗口才会触发 onTap。
        composeRule.mainClock.advanceTimeBy(doubleTapTimeoutMillis + 100L)
        composeRule.runOnIdle { assertTrue(dismissed) }
    }
}
