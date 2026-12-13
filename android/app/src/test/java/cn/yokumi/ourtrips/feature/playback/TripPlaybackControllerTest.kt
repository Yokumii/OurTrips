package cn.yokumi.ourtrips.feature.playback

import cn.yokumi.ourtrips.core.data.preferences.PlaybackSettings
import cn.yokumi.ourtrips.core.model.PlaybackCameraCommand
import cn.yokumi.ourtrips.core.model.PlaybackCameraTransition
import cn.yokumi.ourtrips.core.testing.FakeMediaPreloader
import cn.yokumi.ourtrips.core.testing.FakePlaybackSettingsStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
        assertTrue(overlay.cameraEvent.command is PlaybackCameraCommand.Overview)
        assertEquals(PlaybackCameraTransition.SLIDE_CHANGE, overlay.cameraEvent.transition)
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
        val event = controller.mapOverlay.value!!.cameraEvent
        assertTrue(event.command is PlaybackCameraCommand.Follow)
        assertEquals(PlaybackCameraTransition.SLIDE_CHANGE, event.transition)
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
        assertTrue(controller.uiState.value!!.isFlyover)
        assertEquals(PlaybackCameraTransition.SLIDE_CHANGE, controller.mapOverlay.value!!.cameraEvent.transition)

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
        assertTrue(controller.uiState.value!!.isCardCollapsed)

        // 跳到 Day1 开篇页（索引 1），再进入沉浸放映应自动落到 Stop(0)（索引 2）并展开卡片
        controller.jumpToSlide(1, play = false, animateArrival = false)
        assertTrue(controller.uiState.value!!.currentSlide!!.isDayOpener)

        controller.setStagePresentation(true)
        val ui = controller.uiState.value!!
        assertTrue(ui.isPresentingStage)
        assertFalse(ui.isCardCollapsed)
        assertEquals(PlaybackSlide.Stop(0), ui.currentSlide)
        assertEquals(PlaybackCameraTransition.SLIDE_CHANGE, controller.mapOverlay.value!!.cameraEvent.transition)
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

    @Test
    fun `stop playback moves on arrival to current stop and does not depart early`() = runTest {
        val controller = createController()
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()
        val trip = snapshot.trips.first()
        val p1 = snapshot.places[0]
        val p2 = snapshot.places[1]
        val p3 = p2.copy(
            id = "plc_3",
            name = "南京夫子庙",
            latitude = 32.0209,
            longitude = 118.7890,
        )

        // 构造 A(Day1) -> B(Day2) -> C(Day3) 跨天三地点行程，验证仅在“前往当前站”时移动背景轨迹
        val threeDayMoments = listOf(
            snapshot.moments[0].copy(
                placeId = p1.id,
                occurredAt = "2026-05-01T10:00:00+08:00",
                dateKey = "2026-05-01",
            ),
            snapshot.moments[1].copy(
                placeId = p2.id,
                occurredAt = "2026-05-02T10:00:00+08:00",
                dateKey = "2026-05-02",
            ),
            snapshot.moments[2].copy(
                placeId = p3.id,
                occurredAt = "2026-05-03T10:00:00+08:00",
                dateKey = "2026-05-03",
            ),
        )
        val threeDaySnapshot = snapshot.copy(
            places = listOf(p1, p2, p3),
            trips = listOf(
                trip.copy(
                    startDate = "2026-05-01",
                    endDate = "2026-05-03",
                    dayCount = 3,
                    placeIds = listOf(p1.id, p2.id, p3.id),
                ),
            ),
            moments = threeDayMoments,
        )
        val threeDayPlan = PlaybackPlanBuilder.buildPlan(
            threeDaySnapshot.trips.first(),
            threeDaySnapshot,
            listOf(2026),
        )!!

        assertTrue(controller.load(threeDaySnapshot.trips.first(), threeDaySnapshot, listOf(2026)))
        assertFalse(controller.uiState.value!!.isPresentingStage)

        // Stop(0) (A)：播放过程中轨迹停留在 A，不提前向 B 移动
        val stop0Slide = threeDayPlan.slides.indexOf(PlaybackSlide.Stop(0))
        controller.jumpToSlide(stop0Slide, play = true, animateArrival = false)
        advanceTimeBy(1_500L)
        runCurrent()
        assertEquals(PlaybackSlide.Stop(0), controller.uiState.value!!.currentSlide)
        assertEquals(threeDayPlan.stopBaseDrawnRoutes[0], controller.mapOverlay.value!!.drawnRoute)
        assertEquals(threeDayPlan.stops[0].coordinate, controller.mapOverlay.value!!.activeTip)

        // Stop(0) 播完切入 Day2：轨迹仍在 A
        val stop0RemainingMs = (PlaybackPlanBuilder.baseStopDuration(threeDayPlan.stops[0]) * 1000).toLong() - 1_400L
        advanceTimeBy(stop0RemainingMs)
        runCurrent()
        val day2Slide = controller.uiState.value!!.currentSlide
        assertTrue(day2Slide is PlaybackSlide.Day && day2Slide.firstStopIndex == 1)
        assertEquals(threeDayPlan.stopBaseDrawnRoutes[0], controller.mapOverlay.value!!.drawnRoute)

        // Day2 结束切入 Stop(1) (B)：开始从 A 向 B 移动（含 A -> B 进站时长）
        val day2DurationMs = (PlaybackPlanBuilder.dayDuration((day2Slide as PlaybackSlide.Day).placeNames) * 1000)
            .toLong() + 100L
        advanceTimeBy(day2DurationMs)
        runCurrent()
        assertEquals(PlaybackSlide.Stop(1), controller.uiState.value!!.currentSlide)
        val leg0DurSec = PlaybackPlanBuilder.legDuration(threeDayPlan.legs[0].distanceKm)
        val expectedStop1Dur = PlaybackPlanBuilder.baseStopDuration(threeDayPlan.stops[1]) + leg0DurSec

        // 进站动画完成后抵达 B，并在 Stop(1) 剩余停留期间保持在 B，不提前向 C 移动
        val leg0DurMs = (leg0DurSec * 1000).toLong() + 200L
        advanceTimeBy(leg0DurMs)
        runCurrent()
        assertEquals(PlaybackSlide.Stop(1), controller.uiState.value!!.currentSlide)
        assertEquals(threeDayPlan.stopBaseDrawnRoutes[1], controller.mapOverlay.value!!.drawnRoute)
        assertEquals(threeDayPlan.stops[1].coordinate, controller.mapOverlay.value!!.activeTip)
        assertEquals((leg0DurSec / expectedStop1Dur).toFloat(), controller.slideProgress.value, 0.12f)

        // Stop(1) 播完切入 Day3：轨迹保持在 B
        val stop1RemainingMs = (PlaybackPlanBuilder.baseStopDuration(threeDayPlan.stops[1]) * 1000).toLong()
        advanceTimeBy(stop1RemainingMs)
        runCurrent()
        val day3Slide = controller.uiState.value!!.currentSlide
        assertTrue(day3Slide is PlaybackSlide.Day && day3Slide.firstStopIndex == 2)
        assertEquals(threeDayPlan.stopBaseDrawnRoutes[1], controller.mapOverlay.value!!.drawnRoute)

        // Day3 结束切入终点 Stop(2) (C)：从 B 向 C 移动并最终停留在 C
        val day3DurationMs = (PlaybackPlanBuilder.dayDuration((day3Slide as PlaybackSlide.Day).placeNames) * 1000)
            .toLong() + 100L
        advanceTimeBy(day3DurationMs)
        runCurrent()
        assertEquals(PlaybackSlide.Stop(2), controller.uiState.value!!.currentSlide)
        val leg1DurSec = PlaybackPlanBuilder.legDuration(threeDayPlan.legs[1].distanceKm)
        val expectedStop2Dur = PlaybackPlanBuilder.baseStopDuration(threeDayPlan.stops[2]) + leg1DurSec

        val leg1DurMs = (leg1DurSec * 1000).toLong() + 200L
        advanceTimeBy(leg1DurMs)
        runCurrent()
        assertEquals(threeDayPlan.stopBaseDrawnRoutes[2], controller.mapOverlay.value!!.drawnRoute)
        assertEquals(threeDayPlan.stops[2].coordinate, controller.mapOverlay.value!!.activeTip)
        assertEquals((leg1DurSec / expectedStop2Dur).toFloat(), controller.slideProgress.value, 0.12f)
        controller.stop()
    }

    @Test
    fun `progress bar excludes summary segment and stays full on summary slide`() = runTest {
        val controller = createController()
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()

        assertTrue(controller.load(snapshot.trips.first(), snapshot, listOf(2026)))
        val slides = controller.uiState.value!!.slides

        val standardSegments = progressBarSlides(slides = slides, includeDayOpeners = true)
        val stageSegments = progressBarSlides(slides = slides, includeDayOpeners = false)

        assertTrue(standardSegments.none { it.second == PlaybackSlide.Summary })
        assertTrue(stageSegments.none { it.second == PlaybackSlide.Summary })
        assertEquals(slides.size - 1, standardSegments.size)
        assertEquals(PlaybackSlide.Stop(2), standardSegments.last().second)
        assertEquals(PlaybackSlide.Stop(2), stageSegments.last().second)

        // 进入 Summary 页后，所有进度条分段均保持 100% 满格且 slideProgress 恒为 1f
        controller.jumpToSlide(slides.lastIndex, play = false, animateArrival = false)
        val summaryState = controller.uiState.value!!
        assertEquals(PlaybackSlide.Summary, summaryState.currentSlide)
        assertEquals(1f, controller.slideProgress.value, 1e-6f)
        assertTrue(
            standardSegments.all { (idx, _) ->
                segmentProgressAmount(idx, summaryState.slideIndex, controller.slideProgress.value) == 1f
            },
        )
        assertTrue(
            stageSegments.all { (idx, _) ->
                segmentProgressAmount(idx, summaryState.slideIndex, controller.slideProgress.value) == 1f
            },
        )
        controller.stop()
    }

    @Test
    fun `flyover follow camera uses local polyline tangent heading while moving`() = runTest {
        val store = FakePlaybackSettingsStore(PlaybackSettings(speed = 1.0, isFlyover = true))
        val controller = createController(settingsStore = store)
        val base = PlaybackPlanBuilderTest.samplePlaybackSnapshot()
        val p1 = base.places[0].copy(latitude = 0.0, longitude = 120.0)
        val p2 = base.places[1].copy(latitude = 1.0, longitude = 121.0)
        val bentSegment = base.trips.first().segments.first().copy(
            coordinates = listOf(
                listOf(120.0, 0.0),
                listOf(121.0, 0.0),
                listOf(121.0, 1.0),
            ),
        )
        val snapshot = base.copy(
            places = listOf(p1, p2),
            trips = listOf(base.trips.first().copy(segments = listOf(bentSegment))),
        )

        assertTrue(controller.load(snapshot.trips.first(), snapshot, listOf(2026)))
        // 跳转到 Stop(2) 并开启进站行驶动画（从 Stop(1) 沿 L 形折线驶向 Stop(2)）
        val stop2Slide = controller.uiState.value!!.slides.indexOf(PlaybackSlide.Stop(2))
        controller.jumpToSlide(stop2Slide, play = true, animateArrival = true)

        // 进站前半段（正东，约 90°）
        advanceTimeBy(350L)
        runCurrent()
        val earlyCommand = controller.mapOverlay.value!!.cameraEvent.command as PlaybackCameraCommand.Follow
        assertEquals(90.0, earlyCommand.headingDegrees, 1.5)

        // 进站后半段（正北，约 0°）
        advanceTimeBy(1_000L)
        runCurrent()
        val lateCommand = controller.mapOverlay.value!!.cameraEvent.command as PlaybackCameraCommand.Follow
        assertEquals(0.0, lateCommand.headingDegrees, 1.5)
        controller.stop()
    }

    @Test
    fun `camera event uses monotonic revision and distinguishes slide change from follow tick`() = runTest {
        val controller = createController()
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()

        assertTrue(controller.load(snapshot.trips.first(), snapshot, listOf(2026)))
        val introEvent = controller.mapOverlay.value!!.cameraEvent
        assertEquals(PlaybackCameraTransition.SLIDE_CHANGE, introEvent.transition)

        controller.setCardCollapsed(true)
        val collapseEvent = controller.mapOverlay.value!!.cameraEvent
        assertEquals(PlaybackCameraTransition.SLIDE_CHANGE, collapseEvent.transition)
        assertTrue(collapseEvent.revision > introEvent.revision)

        controller.toggleFlyover()
        val flyoverEvent = controller.mapOverlay.value!!.cameraEvent
        assertEquals(PlaybackCameraTransition.SLIDE_CHANGE, flyoverEvent.transition)
        assertTrue(flyoverEvent.revision > collapseEvent.revision)

        // 跳到 Stop(2) 开启进站动画：先触发 SLIDE_CHANGE，随后跟拍节流帧触发 FOLLOW_TICK
        val stop2Slide = controller.uiState.value!!.slides.indexOf(PlaybackSlide.Stop(2))
        controller.jumpToSlide(stop2Slide, play = true, animateArrival = true)
        val jumpEvent = controller.mapOverlay.value!!.cameraEvent
        assertEquals(PlaybackCameraTransition.SLIDE_CHANGE, jumpEvent.transition)
        assertTrue(jumpEvent.revision > flyoverEvent.revision)

        // 推进 33ms 触发首次跟拍 FOLLOW_TICK
        advanceTimeBy(33L)
        runCurrent()
        val firstFollowEvent = controller.mapOverlay.value!!.cameraEvent
        assertEquals(PlaybackCameraTransition.FOLLOW_TICK, firstFollowEvent.transition)
        assertTrue(firstFollowEvent.revision > jumpEvent.revision)

        // 节流窗口内（33ms < 220ms）不刷新相机，复用同一 cameraEvent 引用且 revision 不变
        advanceTimeBy(33L)
        runCurrent()
        val throttledEvent = controller.mapOverlay.value!!.cameraEvent
        assertSame(firstFollowEvent, throttledEvent)

        // 超过节流窗口（+220ms）后发射下一次 FOLLOW_TICK 且 revision 递增
        advanceTimeBy(220L)
        runCurrent()
        val nextFollowEvent = controller.mapOverlay.value!!.cameraEvent
        assertEquals(PlaybackCameraTransition.FOLLOW_TICK, nextFollowEvent.transition)
        assertTrue(nextFollowEvent.revision > firstFollowEvent.revision)

        controller.stop()
    }

    @Test
    fun `driving frames reuse plannedRoute, stopDots and activeStopLabel references until arrival`() = runTest {
        val controller = createController()
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()

        assertTrue(controller.load(snapshot.trips.first(), snapshot, listOf(2026)))
        val initialPlanned = controller.mapOverlay.value!!.plannedRoute

        // 跳到 Stop(2) 开启进站动画
        val stop2Slide = controller.uiState.value!!.slides.indexOf(PlaybackSlide.Stop(2))
        controller.jumpToSlide(stop2Slide, play = true, animateArrival = true)
        val frame0 = controller.mapOverlay.value!!
        assertSame(initialPlanned, frame0.plannedRoute)

        // 连续推进多帧行驶动画，plannedRoute / stopDots / activeStopLabel 均应复用同一对象引用
        advanceTimeBy(33L)
        runCurrent()
        val frame1 = controller.mapOverlay.value!!
        assertSame(initialPlanned, frame1.plannedRoute)
        assertSame(frame0.stopDots, frame1.stopDots)
        assertSame(frame0.activeStopLabel, frame1.activeStopLabel)

        advanceTimeBy(66L)
        runCurrent()
        val frame2 = controller.mapOverlay.value!!
        assertSame(initialPlanned, frame2.plannedRoute)
        assertSame(frame0.stopDots, frame2.stopDots)
        assertSame(frame0.activeStopLabel, frame2.activeStopLabel)

        // 推进至进站完成，stopDots 更新为到达态（产生新列表），plannedRoute 与 activeStopLabel 仍稳定
        advanceTimeBy(2_500L)
        runCurrent()
        val arrived = controller.mapOverlay.value!!
        assertSame(initialPlanned, arrived.plannedRoute)
        assertSame(frame0.activeStopLabel, arrived.activeStopLabel)
        assertTrue(arrived.stopDots !== frame0.stopDots)

        controller.stop()
    }

    @Test
    fun `slideProgress advances smoothly while non-content ticks do not re-emit uiState`() = runTest {
        val controller = createController()
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()

        assertTrue(controller.load(snapshot.trips.first(), snapshot, listOf(2026)))
        val emissions = mutableListOf<TripPlaybackUiState?>()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            controller.uiState.toList(emissions)
        }

        // Intro 页（3s）：仅推进时间，slideProgress 递增但 uiState 不应重复发射
        val introUi = controller.uiState.value!!
        val countAtIntro = emissions.size
        assertEquals(0f, controller.slideProgress.value, 1e-6f)

        advanceTimeBy(600L)
        runCurrent()
        val progressEarly = controller.slideProgress.value
        assertEquals(0.2f, progressEarly, 0.04f)
        assertSame(introUi, controller.uiState.value)
        assertEquals(countAtIntro, emissions.size)

        advanceTimeBy(900L)
        runCurrent()
        val progressMid = controller.slideProgress.value
        assertTrue(progressMid > progressEarly)
        assertEquals(0.5f, progressMid, 0.04f)
        assertSame(introUi, controller.uiState.value)
        assertEquals(countAtIntro, emissions.size)

        // 跳到多图站点 Stop(0)（2 张图，3s）：首张图停留期不重复发射 uiState，切至第 2 张图时才发射
        controller.jumpToSlide(2, play = true, animateArrival = false)
        val stopUi = controller.uiState.value!!
        val countAtStop = emissions.size
        assertEquals(0, stopUi.photoIndex)
        assertEquals(0f, controller.slideProgress.value, 1e-6f)

        advanceTimeBy(600L)
        runCurrent()
        assertTrue(controller.slideProgress.value > 0.1f)
        assertSame(stopUi, controller.uiState.value)
        assertEquals(countAtStop, emissions.size)

        advanceTimeBy(1_200L)
        runCurrent()
        assertEquals(1, controller.uiState.value!!.photoIndex)
        assertEquals(countAtStop + 1, emissions.size)

        // 总结页 slideProgress 为 1f，退出回放后归零
        controller.jumpToSlide(stopUi.slides.lastIndex, play = false, animateArrival = false)
        assertEquals(1f, controller.slideProgress.value, 1e-6f)

        controller.stop()
        assertEquals(0f, controller.slideProgress.value, 1e-6f)
        collectJob.cancel()
    }

    @Test
    fun `delayed persisted settings sync updates active playback state and overlay when not overridden`() = runTest {
        val gate = CompletableDeferred<PlaybackSettings>()
        val store = FakePlaybackSettingsStore(
            initial = PlaybackSettings.Default,
            onEnsureLoaded = { gate.await() },
        )
        val controller = createController(settingsStore = store)
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()

        // 在设置尚未从磁盘加载完成前启动回放并定位到站点
        assertTrue(controller.load(snapshot.trips.first(), snapshot, listOf(2026), startMomentId = "mom_1"))
        runCurrent()
        assertEquals(1.0, controller.uiState.value!!.speed, 1e-6)
        assertFalse(controller.uiState.value!!.isFlyover)
        val initialRev = controller.mapOverlay.value!!.cameraEvent.revision

        // 磁盘加载完成：应自动同步倍速与 3D 飞越，并更新相机指令
        gate.complete(PlaybackSettings(speed = 1.5, isFlyover = true))
        runCurrent()

        val syncedUi = controller.uiState.value!!
        assertEquals(1.5, syncedUi.speed, 1e-6)
        assertTrue(syncedUi.isFlyover)
        val syncedEvent = controller.mapOverlay.value!!.cameraEvent
        assertTrue(syncedEvent.revision > initialRev)
        assertEquals(PlaybackCameraTransition.SLIDE_CHANGE, syncedEvent.transition)
        val follow = syncedEvent.command as PlaybackCameraCommand.Follow
        assertTrue(follow.flyover)
        controller.stop()
    }

    @Test
    fun `delayed persisted settings do not overwrite explicit local user override`() = runTest {
        val gate = CompletableDeferred<PlaybackSettings>()
        val store = FakePlaybackSettingsStore(
            initial = PlaybackSettings.Default,
            onEnsureLoaded = { gate.await() },
        )
        val controller = createController(settingsStore = store)
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()

        assertTrue(controller.load(snapshot.trips.first(), snapshot, listOf(2026), startMomentId = "mom_1"))
        // 用户主动切换倍速（1.0 -> 1.5）
        controller.cycleSpeed()
        runCurrent()
        assertEquals(1.5, controller.uiState.value!!.speed, 1e-6)

        // 磁盘旧值（2.0, flyover=true）晚到时不应覆盖用户的本地覆盖态
        gate.complete(PlaybackSettings(speed = 2.0, isFlyover = true))
        runCurrent()

        assertEquals(1.5, controller.uiState.value!!.speed, 1e-6)
        assertFalse(controller.uiState.value!!.isFlyover)
        controller.stop()
    }
}
