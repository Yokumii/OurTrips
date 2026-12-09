package cn.yokumi.ourtrips.feature.playback

import cn.yokumi.ourtrips.core.data.preferences.PlaybackSettings
import cn.yokumi.ourtrips.core.model.PlaybackCameraCommand
import cn.yokumi.ourtrips.core.testing.FakeMediaPreloader
import cn.yokumi.ourtrips.core.testing.FakePlaybackSettingsStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐站回放状态机控制器单元测试：验证时间轴推进、倍速/飞越持久化、Stage 跳过每日开篇、灯箱暂停恢复与图片预加载。 */
@OptIn(ExperimentalCoroutinesApi::class)
class TripPlaybackControllerTest {

    private fun TestScope.createController(
        settingsStore: FakePlaybackSettingsStore = FakePlaybackSettingsStore(),
        preloader: FakeMediaPreloader = FakeMediaPreloader(),
    ): TripPlaybackController {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return TripPlaybackController(
            scope = backgroundScope,
            settingsStore = settingsStore,
            mediaPreloader = preloader,
            preloadDispatcher = dispatcher,
            nowMillis = { testScheduler.currentTime },
        )
    }

    @Test
    fun `load initializes intro slide, overview camera and preloads next stop media`() = runTest {
        val preloader = FakeMediaPreloader()
        val controller = createController(preloader = preloader)
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()

        assertTrue(controller.load(snapshot.trips.first(), snapshot, listOf(2026)))
        runCurrent()

        assertTrue(controller.isActive.value)
        val ui = controller.uiState.value!!
        assertEquals(0, ui.slideIndex)
        assertEquals(PlaybackSlide.Intro, ui.currentSlide)
        assertTrue(ui.isPlaying)

        val overlay = controller.mapOverlay.value!!
        assertTrue(overlay.cameraCommand is PlaybackCameraCommand.Overview)
        assertNull(overlay.activeTip)
        assertTrue(preloader.preloadedPaths.contains("/m/1.jpg"))
        assertTrue(preloader.preloadedPaths.contains("/m/1_t.jpg"))
        controller.stop()
    }

    @Test
    fun `load with startMomentId jumps directly to target stop`() = runTest {
        val controller = createController()
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()

        assertTrue(controller.load(snapshot.trips.first(), snapshot, listOf(2026), startMomentId = "mom_3"))
        val ui = controller.uiState.value!!
        assertEquals(PlaybackSlide.Stop(2), ui.currentSlide)
        assertTrue(controller.mapOverlay.value!!.cameraCommand is PlaybackCameraCommand.Follow)
        controller.stop()
    }

    @Test
    fun `cycleSpeed and toggleFlyover persist preferences and update state`() = runTest {
        val store = FakePlaybackSettingsStore(PlaybackSettings(speed = 1.0, isFlyover = false))
        val controller = createController(settingsStore = store)
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()

        controller.load(snapshot.trips.first(), snapshot, listOf(2026))
        controller.cycleSpeed()
        controller.toggleFlyover()
        runCurrent()

        assertEquals(1.5, store.settings.value.speed, 1e-6)
        assertTrue(store.settings.value.isFlyover)
        assertTrue(controller.mapOverlay.value!!.isFlyover)

        controller.cycleSpeed()
        controller.cycleSpeed()
        runCurrent()
        assertEquals(1.0, store.settings.value.speed, 1e-6)
        controller.stop()
    }

    @Test
    fun `stage mode skips day openers and resets collapse`() = runTest {
        val controller = createController()
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()

        controller.load(snapshot.trips.first(), snapshot, listOf(2026))
        controller.setCardCollapsed(true)
        assertEquals(110f, controller.mapOverlay.value!!.bottomInsetHintDp, 0.1f)

        // 跳到 Day1 开篇页（索引 1），再进入沉浸放映应自动落到 Stop(0)（索引 2）并展开卡片
        controller.jumpToSlide(1, play = false, animateArrival = false)
        assertTrue(controller.uiState.value!!.currentSlide!!.isDayOpener)

        controller.setStagePresentation(true)
        val ui = controller.uiState.value!!
        assertTrue(ui.isPresentingStage)
        assertFalse(ui.isCardCollapsed)
        assertEquals(PlaybackSlide.Stop(0), ui.currentSlide)
        assertEquals(430f, controller.mapOverlay.value!!.bottomInsetHintDp, 0.1f)
        controller.stop()
    }

    @Test
    fun `tick loop animates arrival leg, steps photos and pauses on summary`() = runTest {
        val controller = createController()
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()

        controller.load(snapshot.trips.first(), snapshot, listOf(2026))
        // 推进 3.2s：Intro(3s) 结束自动切到 Day1
        advanceTimeBy(3_200L)
        runCurrent()
        assertTrue(controller.uiState.value!!.currentSlide is PlaybackSlide.Day)

        // 跳到 Stop(0)（2 张图，3s 停留），推进 2s 验证自动切到第 2 张照片
        controller.jumpToSlide(2, play = true, animateArrival = false)
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(1, controller.uiState.value!!.photoIndex)

        // 跳到 Stop(1)，再 nextSlide 进入 Day2 -> Stop(2) 触发进站动画
        controller.jumpToSlide(3, play = true, animateArrival = false)
        controller.jumpToSlide(5, play = true, animateArrival = true)
        advanceTimeBy(500L)
        runCurrent()
        assertNotNull(controller.mapOverlay.value!!.activeTip)

        // 足够推进直到到达 Summary 自动停止播放
        advanceTimeBy(20_000L)
        runCurrent()
        assertEquals(PlaybackSlide.Summary, controller.uiState.value!!.currentSlide)
        assertFalse(controller.uiState.value!!.isPlaying)
        controller.stop()
    }

    @Test
    fun `lightbox pause and resume restore prior play state and snapshot deletion stops playback`() = runTest {
        val controller = createController()
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()

        controller.load(snapshot.trips.first(), snapshot, listOf(2026))
        assertTrue(controller.uiState.value!!.isPlaying)

        controller.pauseForLightbox()
        assertFalse(controller.uiState.value!!.isPlaying)

        controller.resumeAfterLightboxIfNeeded()
        assertTrue(controller.uiState.value!!.isPlaying)

        controller.pauseForBackground()
        assertFalse(controller.uiState.value!!.isPlaying)

        // 快照中移除该旅程 -> 自动退出回放
        controller.onSnapshotUpdated(snapshot.copy(trips = emptyList()))
        assertFalse(controller.isActive.value)
        assertNull(controller.uiState.value)
        assertNull(controller.mapOverlay.value)
    }
}
