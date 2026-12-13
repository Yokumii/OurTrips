package cn.yokumi.ourtrips.feature.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yokumi.ourtrips.core.model.CostInfo
import cn.yokumi.ourtrips.core.model.CostKind
import cn.yokumi.ourtrips.core.model.CostVerdict
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.core.model.TripDTO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 逐站回放双形态覆盖层 Compose UI 插桩测试（无 Hilt 依赖，纯参数驱动）。 */
@RunWith(AndroidJUnit4::class)
class TripPlaybackOverlayTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleUiState(
        slideIndex: Int = 0,
        isCardCollapsed: Boolean = false,
        isPresentingStage: Boolean = false,
        isPlaying: Boolean = true,
        speed: Double = 1.0,
        isFlyover: Boolean = false,
    ): TripPlaybackUiState {
        val place = PlaceDTO(
            id = "plc_1",
            spaceId = "spc_1",
            name = "西湖断桥（北口）",
            latitude = 30.2587,
            longitude = 120.1510,
            kind = "spot",
            province = "浙江省",
            city = "杭州市",
            district = "西湖区",
            note = "",
            createdBy = "usr_1",
            updatedAt = "2026-05-01T09:00:00Z",
        )
        val moment = MomentDTO(
            id = "mom_1",
            spaceId = "spc_1",
            tripId = "trp_1",
            placeId = place.id,
            authorId = "usr_1",
            authorName = "林岚",
            authorAvatarColor = "#3b82f6",
            kind = MomentKind.MOMENT,
            occurredAt = "2026-05-01T09:30:00+08:00",
            dateKey = "2026-05-01",
            text = "清晨微风吹过西湖水面",
            cost = CostInfo(
                kind = CostKind.FOOD,
                items = listOf("片儿川"),
                verdict = CostVerdict.GOOD,
                amount = 38.0,
                currency = "CNY",
            ),
            media = emptyList(),
            createdAt = "2026-05-01T09:30:00Z",
            updatedAt = "2026-05-01T09:30:00Z",
        )
        val trip = TripDTO(
            id = "trp_1",
            spaceId = "spc_1",
            slug = "west-lake",
            title = "西湖两日漫步",
            startDate = "2026-05-01",
            endDate = "2026-05-02",
            description = "初夏环湖",
            color = "#3b82f6",
            straightLegs = emptyList(),
            waypoints = listOf(place.id),
            createdBy = "usr_1",
            dayCount = 2,
            placeIds = listOf(place.id),
            momentIds = listOf(moment.id),
            photoCount = 0,
            drivingKm = 42.0,
            totalKm = 42.0,
            segments = emptyList(),
        )
        val stop = PlaybackStop(
            id = moment.id,
            stopIndex = 0,
            moment = moment,
            place = place,
            day = 1,
            dateKey = "2026-05-01",
            time = "09:30",
        )
        val slides = listOf(
            PlaybackSlide.Intro,
            PlaybackSlide.Day(day = 1, dateKey = "2026-05-01", placeNames = listOf("西湖断桥"), firstStopIndex = 0),
            PlaybackSlide.Stop(stopIndex = 0),
            PlaybackSlide.Summary,
        )
        return TripPlaybackUiState(
            trip = trip,
            spaceName = "我们的旅程",
            isOrganization = true,
            tripColorHex = "#3b82f6",
            stops = listOf(stop),
            slides = slides,
            covers = emptyList(),
            summaryStats = listOf(
                PlaybackSummaryStat("2", PlaybackStatKind.DAYS),
                PlaybackSummaryStat("1", PlaybackStatKind.MOMENTS),
            ),
            slideIndex = slideIndex,
            photoIndex = 0,
            isPlaying = isPlaying,
            isPresentingStage = isPresentingStage,
            isCardCollapsed = isCardCollapsed,
            speed = speed,
            isFlyover = isFlyover,
            activeMode = RouteMode.CAR,
            currentClock = PlaybackClock(day = 1, dateKey = "2026-05-01", time = "09:30"),
        )
    }

    @Test
    fun standardOverlayCyclesSlidesCollapseSpeedFlyoverAndClose() {
        var uiState by mutableStateOf(sampleUiState(slideIndex = 0))
        var closed = false
        var speedClicks = 0
        var flyoverToggles = 0

        composeRule.setContent {
            TripPlaybackOverlayContent(
                state = uiState,
                isMapCanvasDark = false,
                supports3DFlyover = true,
                actions = PlaybackUiActions(
                    onNextSlide = { uiState = uiState.copy(slideIndex = (uiState.slideIndex + 1).coerceAtMost(3)) },
                    onPreviousSlide = {
                        uiState = uiState.copy(slideIndex = (uiState.slideIndex - 1).coerceAtLeast(0))
                    },
                    onTogglePlayPause = { uiState = uiState.copy(isPlaying = !uiState.isPlaying) },
                    onCycleSpeed = {
                        speedClicks += 1
                        uiState = uiState.copy(speed = 1.5)
                    },
                    onToggleFlyover = {
                        flyoverToggles += 1
                        uiState = uiState.copy(isFlyover = !uiState.isFlyover)
                    },
                    onSetCardCollapsed = { uiState = uiState.copy(isCardCollapsed = it) },
                    onSetStagePresentation = { uiState = uiState.copy(isPresentingStage = it) },
                    onClose = { closed = true },
                ),
                onOpenLightbox = { _, _ -> },
                onOpenCalendarDate = {},
                slideProgressProvider = { 0.5f },
            )
        }

        // Intro 页与顶部时钟胶囊展示
        composeRule.onNodeWithTag("playback.liveClockPill").assertIsDisplayed()
        composeRule.onNodeWithTag("playback.card").assertIsDisplayed()
        composeRule.onNodeWithText("西湖两日漫步").assertIsDisplayed()

        // 切至 Day Opener -> Stop 页，验证正文与美食评价展示
        composeRule.onNodeWithTag("playback.nextButton").performClick()
        composeRule.onNodeWithTag("playback.nextButton").performClick()
        composeRule.onNodeWithText("清晨微风吹过西湖水面").assertIsDisplayed()
        composeRule.onNodeWithText("片儿川").assertIsDisplayed()

        // 切至 Summary 页验证重播按钮
        composeRule.onNodeWithTag("playback.nextButton").performClick()
        composeRule.onNodeWithTag("playback.replayButton").assertIsDisplayed()

        // 倍速与飞越切换
        composeRule.onNodeWithTag("playback.speedButton").performClick()
        composeRule.onNodeWithTag("playback.flyoverButton").performClick()
        composeRule.onNodeWithText("1.5×").assertIsDisplayed()

        // 折叠为迷你条并退出
        composeRule.onNodeWithTag("playback.collapseButton").performClick()
        composeRule.onNodeWithTag("playback.miniBar").assertIsDisplayed()
        composeRule.onNodeWithTag("playback.closeButton").performClick()

        composeRule.runOnIdle {
            assertEquals(1, speedClicks)
            assertEquals(1, flyoverToggles)
            assertTrue(closed)
        }
    }

    @Test
    fun stageModeShowsPolaroidCardAndExitsBackToStandardCard() {
        var uiState by mutableStateOf(sampleUiState(slideIndex = 2, isPresentingStage = true, isPlaying = false))

        composeRule.setContent {
            TripPlaybackOverlayContent(
                state = uiState,
                isMapCanvasDark = true,
                supports3DFlyover = false,
                actions = PlaybackUiActions(
                    onSetStagePresentation = { uiState = uiState.copy(isPresentingStage = it) },
                ),
                onOpenLightbox = { _, _ -> },
                onOpenCalendarDate = {},
                slideProgressProvider = { 0.5f },
            )
        }

        composeRule.onNodeWithTag("playback.stageOverlay").assertIsDisplayed()
        composeRule.onNodeWithTag("playback.stagePolaroidCard").assertIsDisplayed()
        composeRule.onNodeWithText("我们的旅程").assertIsDisplayed()

        composeRule.onNodeWithTag("playback.exitStageButton").performClick()
        composeRule.onNodeWithTag("playback.card").assertIsDisplayed()
    }

    @Test
    fun exportVideoButtonsTriggerCallbackInStandardAndStageModes() {
        var exportClicks = 0
        var uiState by mutableStateOf(sampleUiState(slideIndex = 0, isPresentingStage = false, isPlaying = false))

        composeRule.setContent {
            TripPlaybackOverlayContent(
                state = uiState,
                isMapCanvasDark = false,
                supports3DFlyover = true,
                actions = PlaybackUiActions(
                    onExportVideo = { exportClicks += 1 },
                    onSetStagePresentation = { uiState = uiState.copy(isPresentingStage = it) },
                ),
                onOpenLightbox = { _, _ -> },
                onOpenCalendarDate = {},
            )
        }

        composeRule.onNodeWithTag("playback.exportVideoButton").performClick()
        composeRule.onNodeWithTag("playback.stageButton").performClick()
        composeRule.onNodeWithTag("playback.stageExportVideoButton").performClick()

        composeRule.runOnIdle {
            assertEquals(2, exportClicks)
        }
    }
}
