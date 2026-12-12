package cn.yokumi.ourtrips.feature.playback.export

import cn.yokumi.ourtrips.core.data.preferences.VideoExportAspectRatio
import cn.yokumi.ourtrips.core.data.preferences.VideoExportSettings
import cn.yokumi.ourtrips.feature.playback.PlaybackPlanBuilderTest
import cn.yokumi.ourtrips.feature.playback.PlaybackSlide
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 确定性视频时间轴规划器与导出配置模型单元测试。 */
class TripVideoPlanBuilderTest {

    @Test
    fun `build returns null when trip has no moments`() {
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()
        val emptyTrip = snapshot.trips.first().copy(momentIds = emptyList())
        val plan = TripVideoPlanBuilder.build(
            trip = emptyTrip,
            snapshot = snapshot,
            availableYears = listOf(2026),
            speed = 1.0,
        )
        assertNull(plan)
    }

    @Test
    fun `build generates deterministic Story Stage segments, chapters and frame count`() {
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()
        val trip = snapshot.trips.first()
        val plan = TripVideoPlanBuilder.build(
            trip = trip,
            snapshot = snapshot,
            availableYears = listOf(2026),
            speed = 1.0,
            locale = Locale.SIMPLIFIED_CHINESE,
        )
        assertNotNull(plan)
        plan!!

        // Story Stage 不包含 Day Opener 独立段：Intro + 3 Stops + Summary = 5 段
        assertEquals(5, plan.segments.size)
        assertEquals(PlaybackSlide.Intro, plan.segments[0].slide)
        assertEquals(PlaybackSlide.Stop(0), plan.segments[1].slide)
        assertEquals(PlaybackSlide.Stop(1), plan.segments[2].slide)
        assertEquals(PlaybackSlide.Stop(2), plan.segments[3].slide)
        assertEquals(PlaybackSlide.Summary, plan.segments[4].slide)

        // 首站与同地点第二站无进站动画，跨城第三站有进站动画
        assertEquals(0.0, plan.segments[1].arrivalDelaySec, 1e-6)
        assertNull(plan.segments[1].arrivalLegIndex)
        assertEquals(0.0, plan.segments[2].arrivalDelaySec, 1e-6)
        assertNull(plan.segments[2].arrivalLegIndex)
        assertTrue(plan.segments[3].arrivalDelaySec > 0.0)
        assertEquals(1, plan.segments[3].arrivalLegIndex)

        // 章节目录：00:00 标题 + 第 1 天 + 第 2 天 + 旅程回顾
        assertEquals(4, plan.chapters.size)
        assertEquals("00:00", plan.chapters[0].timestamp)
        assertEquals("杭沪双城记", plan.chapters[0].title)
        assertTrue(plan.chapters[1].title.startsWith("第 1 天"))
        assertTrue(plan.chapters[2].title.startsWith("第 2 天"))
        assertEquals("旅程回顾", plan.chapters[3].title)
        assertTrue(plan.chapters[1].seconds <= plan.chapters[2].seconds)
        assertTrue(plan.chapters[2].seconds < plan.chapters[3].seconds)

        // 时间轴首尾衔接连续，总帧数与总微秒数一致
        for (i in 1 until plan.segments.size) {
            assertEquals(plan.segments[i - 1].endTimeSec, plan.segments[i].startTimeSec, 1e-6)
        }
        assertEquals(plan.totalDurationSec, plan.segments.last().endTimeSec, 1e-6)
        assertTrue(plan.totalFrames >= TripVideoPlan.FPS)
        assertEquals(plan.totalFrames * 1_000_000L / TripVideoPlan.FPS, plan.totalDurationUs)
    }

    @Test
    fun `speed scales intro and stops while keeping summary hold duration constant`() {
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()
        val trip = snapshot.trips.first()
        val plan1x = TripVideoPlanBuilder.build(trip, snapshot, listOf(2026), speed = 1.0)!!
        val plan2x = TripVideoPlanBuilder.build(trip, snapshot, listOf(2026), speed = 2.0)!!

        assertEquals(plan1x.segments[0].durationSec / 2.0, plan2x.segments[0].durationSec, 1e-6)
        assertEquals(plan1x.segments[3].arrivalDelaySec / 2.0, plan2x.segments[3].arrivalDelaySec, 1e-6)
        assertEquals(plan1x.segments[3].durationSec / 2.0, plan2x.segments[3].durationSec, 1e-6)
        assertEquals(TripVideoPlanBuilder.SUMMARY_HOLD_DURATION_SEC, plan1x.segments.last().durationSec, 1e-6)
        assertEquals(TripVideoPlanBuilder.SUMMARY_HOLD_DURATION_SEC, plan2x.segments.last().durationSec, 1e-6)
        assertTrue(plan2x.totalDurationSec < plan1x.totalDurationSec)
    }

    @Test
    fun `stop duration clamps between min and max bounds`() {
        val snapshot = PlaybackPlanBuilderTest.samplePlaybackSnapshot()
        val trip = snapshot.trips.first()
        val plan = TripVideoPlanBuilder.build(trip, snapshot, listOf(2026), speed = 1.0)!!

        val shortStop = plan.stops[1]
        assertEquals(TripVideoPlanBuilder.STOP_MIN_DURATION_SEC, TripVideoPlanBuilder.baseStopDuration(shortStop), 1e-6)

        val longTextStop = shortStop.copy(moment = shortStop.moment.copy(text = "旅".repeat(200)))
        assertEquals(
            TripVideoPlanBuilder.STOP_MAX_DURATION_SEC,
            TripVideoPlanBuilder.baseStopDuration(longTextStop),
            1e-6,
        )
    }

    @Test
    fun `config, appearance and aspect ratio helpers behave as expected`() {
        assertEquals(1080, VideoExportAspectRatio.PORTRAIT.width)
        assertEquals(1920, VideoExportAspectRatio.PORTRAIT.height)
        assertEquals("1080×1920", VideoExportAspectRatio.PORTRAIT.resolutionLabel)
        assertEquals(VideoExportAspectRatio.LANDSCAPE, VideoExportAspectRatio.fromStorageValue("landscape"))
        assertEquals(VideoExportAspectRatio.PORTRAIT, VideoExportAspectRatio.fromStorageValue("unknown"))

        assertTrue(TripVideoAppearance.AUTO.resolveDark(mapIsDark = true))
        assertFalse(TripVideoAppearance.AUTO.resolveDark(mapIsDark = false))
        assertFalse(TripVideoAppearance.LIGHT.resolveDark(mapIsDark = true))
        assertTrue(TripVideoAppearance.DARK.resolveDark(mapIsDark = false))

        val settings = VideoExportSettings(
            aspectRatio = VideoExportAspectRatio.LANDSCAPE,
            respectsSafeArea = false,
            isFlyover = true,
            speed = 1.5,
        )
        val config = TripVideoExportConfig.fromSettings(settings, appearance = TripVideoAppearance.DARK)
        assertEquals(settings, config.toSettings())
    }
}
