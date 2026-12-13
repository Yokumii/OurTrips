package cn.yokumi.ourtrips.feature.playback.export

import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.data.preferences.VideoExportAspectRatio
import cn.yokumi.ourtrips.feature.playback.PlaybackPlanBuilderTest
import cn.yokumi.ourtrips.feature.playback.PlaybackSlide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 确定性视频帧状态求值器单元测试。 */
class TripVideoFrameEvaluatorTest {

    @Test
    fun `evaluates intro, arrival leg, multi-photo dwell and summary frames deterministically`() {
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()
        val trip = snapshot.trips.first()
        val plan = TripVideoPlanBuilder.build(
            trip = trip,
            snapshot = snapshot,
            availableYears = listOf(2026),
            speed = 1.0,
        )!!
        val evaluator = TripVideoFrameEvaluator(
            plan = plan,
            config = TripVideoExportConfig(
                aspectRatio = VideoExportAspectRatio.PORTRAIT,
                respectsSafeArea = true,
                flyover = true,
            ),
            mapSettings = MapSettings.Default,
            use3DBasemap = false,
        )

        // 1. Intro 第 0 帧
        val introFrame = evaluator.advanceFrame(timeSec = 0.0, frameIndex = 0)
        assertEquals(PlaybackSlide.Intro, introFrame.segment.slide)
        assertTrue(introFrame.state.drawnRoute.isEmpty())
        assertNull(introFrame.state.activeTip)
        assertEquals(-1, introFrame.state.drawnStopIndex)
        assertEquals(0.0, introFrame.camera.pitch, 1e-6)

        // 2. 首站（有 2 张图）停驻阶段：后半段切至第 2 张图并计算淡入进度
        val stop0Seg = plan.segments[1]
        val stop0Mid = evaluator.advanceFrame(
            timeSec = stop0Seg.startTimeSec + stop0Seg.durationSec * 0.55,
            frameIndex = 120,
        )
        assertEquals(PlaybackSlide.Stop(0), stop0Mid.segment.slide)
        assertEquals(1, stop0Mid.state.photoIndex)
        assertTrue(stop0Mid.state.photoCrossfade in 0f..1f)
        assertNotNull(stop0Mid.state.activePlaceLabel)

        // 3. 第三站进站行驶中（跨城有 arrivalDelay）：tip 在路上移动且航向非空
        val stop2Seg = plan.segments[3]
        assertTrue(stop2Seg.arrivalDelaySec > 0.0)
        val arriving = evaluator.advanceFrame(
            timeSec = stop2Seg.startTimeSec + stop2Seg.arrivalDelaySec * 0.5,
            frameIndex = 300,
        )
        assertEquals(PlaybackSlide.Stop(2), arriving.segment.slide)
        assertEquals(1, arriving.state.drawnStopIndex)
        assertNotNull(arriving.state.activeTip)
        assertNotNull(arriving.state.heading)
        assertTrue(arriving.camera.pitch > 0.0)

        // 4. Summary 结尾帧：路线全部绘完、无车头
        val summarySeg = plan.segments.last()
        val summaryFrame = evaluator.advanceFrame(
            timeSec = summarySeg.startTimeSec + 0.5,
            frameIndex = 500,
        )
        assertEquals(PlaybackSlide.Summary, summaryFrame.segment.slide)
        assertEquals(plan.plannedRoute, summaryFrame.state.drawnRoute)
        assertNull(summaryFrame.state.activeTip)
        assertEquals(plan.stops.lastIndex, summaryFrame.state.drawnStopIndex)
    }

    @Test
    fun `activeMapWindow adapts to portrait safe area and landscape layout`() {
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()
        val plan = TripVideoPlanBuilder.build(snapshot.trips.first(), snapshot, listOf(2026), speed = 1.0)!!

        val portraitSafe = TripVideoFrameEvaluator(
            plan = plan,
            config = TripVideoExportConfig(aspectRatio = VideoExportAspectRatio.PORTRAIT, respectsSafeArea = true),
            mapSettings = MapSettings.Default,
            use3DBasemap = false,
        )
        val portraitFull = TripVideoFrameEvaluator(
            plan = plan,
            config = TripVideoExportConfig(aspectRatio = VideoExportAspectRatio.PORTRAIT, respectsSafeArea = false),
            mapSettings = MapSettings.Default,
            use3DBasemap = false,
        )
        val landscape = TripVideoFrameEvaluator(
            plan = plan,
            config = TripVideoExportConfig(aspectRatio = VideoExportAspectRatio.LANDSCAPE, respectsSafeArea = true),
            mapSettings = MapSettings.Default,
            use3DBasemap = false,
        )

        // 竖屏安全区应为右侧点赞栏与底部文案留出更大边距
        assertTrue(portraitSafe.safeRect.width < portraitFull.safeRect.width)
        assertTrue(portraitSafe.safeRect.height < portraitFull.safeRect.height)

        // 横屏模式下 Stop 地图窗口位于左侧约 54% 区域
        val landStopWin = landscape.activeMapWindow(PlaybackSlide.Stop(0))
        assertTrue(landStopWin.width < landscape.safeRect.width * 0.6)
        assertEquals(landscape.safeRect.left, landStopWin.left, 1e-6)
    }
}
