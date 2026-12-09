package cn.yokumi.ourtrips.feature.playback

import cn.yokumi.ourtrips.core.data.preferences.PlaybackSettings
import cn.yokumi.ourtrips.core.geo.GeoMath
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.core.model.RouteSegment
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.StraightLeg
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.testing.Fixtures
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.core.text.RegionText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐站回放纯计算编排器、墨卡托折线采样与基础地理/文本工具单元测试。 */
class PlaybackPlanBuilderTest {

    @Test
    fun `geo bearing, tripDayNumber and shortPlaceName match cross-platform rules`() {
        val north = GeoMath.bearingDegrees(LatLng(30.0, 120.0), LatLng(31.0, 120.0))
        val east = GeoMath.bearingDegrees(LatLng(0.0, 120.0), LatLng(0.0, 121.0))
        assertEquals(0.0, north, 0.5)
        assertEquals(90.0, east, 0.5)

        assertEquals(1, DateText.tripDayNumber("2026-05-01", "2026-05-01"))
        assertEquals(3, DateText.tripDayNumber("2026-05-03", "2026-05-01"))
        assertEquals(1, DateText.tripDayNumber("2026-04-30", "2026-05-01"))

        assertEquals("西湖断桥", RegionText.shortPlaceName("西湖断桥（北门）"))
        assertEquals("外滩", RegionText.shortPlaceName("外滩 (观景台)"))
        assertEquals("（纯括号）", RegionText.shortPlaceName("（纯括号）"))
    }

    @Test
    fun `measured line walks smoothly from 0 to 1 in Mercator space`() {
        val a = LatLng(30.0, 120.0)
        val b = LatLng(31.0, 121.0)
        val c = LatLng(32.0, 122.0)
        val line = PlaybackMeasuredLine.fromCoordinates(listOf(a, b, c))
        assertTrue(!line.isZeroLength)

        val startWalk = line.walk(0.0)
        assertNotNull(startWalk)
        assertEquals(a, startWalk!!.tip)
        assertEquals(1, startWalk.passed.size)

        val midWalk = line.walk(0.5)
        assertNotNull(midWalk)
        assertTrue(midWalk!!.tip.latitude > 30.5 && midWalk.tip.latitude < 31.5)
        assertTrue(midWalk.passed.size >= 2)

        val endWalk = line.walk(1.0)
        assertNotNull(endWalk)
        assertEquals(c.latitude, endWalk!!.tip.latitude, 1e-6)
        assertEquals(c.longitude, endWalk.tip.longitude, 1e-6)

        assertNull(PlaybackMeasuredLine.Empty.walk(0.5))
        assertNull(PlaybackMeasuredLine.fromCoordinates(listOf(a)).walk(0.5)?.headingDegrees)

        // L 形折线（先正东、后正北）在前半与后半分别返回对应切线航向
        val lShape = PlaybackMeasuredLine.fromCoordinates(
            listOf(LatLng(0.0, 120.0), LatLng(0.0, 121.0), LatLng(1.0, 121.0)),
        )
        val firstLegWalk = lShape.walk(0.25)!!
        val secondLegWalk = lShape.walk(0.75)!!
        assertEquals(90.0, firstLegWalk.headingDegrees!!, 1.0)
        assertEquals(0.0, secondLegWalk.headingDegrees!!, 1.0)
    }

    @Test
    fun `buildPlan generates Intro, Day openers, Stops, Summary, covers and cumulative routes`() {
        val snapshot = samplePlaybackSnapshot()
        val trip = snapshot.trips.first()
        val plan = PlaybackPlanBuilder.buildPlan(
            trip = trip,
            snapshot = snapshot,
            availableYears = listOf(2026),
        )
        assertNotNull(plan)
        plan!!

        // 3 个时刻分布在 2 天 -> Intro + Day1 + Stop0 + Stop1 + Day2 + Stop2 + Summary = 7 页
        assertEquals(3, plan.stops.size)
        assertEquals(2, plan.legs.size)
        assertEquals(7, plan.slides.size)
        assertEquals(PlaybackSlide.Intro, plan.slides[0])
        val day1 = plan.slides[1] as PlaybackSlide.Day
        assertEquals(1, day1.day)
        assertEquals(listOf("西湖断桥"), day1.placeNames)
        assertEquals(PlaybackSlide.Stop(0), plan.slides[2])
        assertEquals(PlaybackSlide.Stop(1), plan.slides[3])
        val day2 = plan.slides[4] as PlaybackSlide.Day
        assertEquals(2, day2.day)
        assertEquals(listOf("上海外滩"), day2.placeNames)
        assertEquals(PlaybackSlide.Stop(2), plan.slides[5])
        assertEquals(PlaybackSlide.Summary, plan.slides[6])

        // 同一地点相邻两站（Stop0 -> Stop1）应为零长度段，Stop1 -> Stop2 使用真实路网段
        assertTrue(plan.legs[0].isZeroLength)
        assertEquals(RouteMode.CAR, plan.legs[1].mode)
        assertTrue(!plan.legs[1].isZeroLength)
        assertTrue(plan.summaryStats.contains(PlaybackSummaryStat("2", PlaybackStatKind.DRIVING_HOURS)))

        // 封面三轮选图：先各天首图（med_1, med_3），再补其余首图与附加图（med_2）
        assertEquals(listOf("med_1", "med_3", "med_2"), plan.covers.map { it.id })
        assertEquals(3, plan.stopBaseDrawnRoutes.size)
        assertTrue(plan.plannedRoutePoints.size >= 2)
    }

    @Test
    fun `interpolateClock handles same-day, cross-midnight and missing time`() {
        val snapshot = samplePlaybackSnapshot()
        val plan = PlaybackPlanBuilder.buildPlan(snapshot.trips.first(), snapshot, listOf(2026))!!
        val s0 = plan.stops[0] // Day 1 09:00
        val s1 = plan.stops[1] // Day 1 11:00
        val midSameDay = PlaybackPlanBuilder.interpolateClock(s0, s1, 0.5)
        assertEquals(1, midSameDay.day)
        assertEquals("10:00", midSameDay.time)

        val nightFrom = s1.copy(day = 1, dateKey = "2026-05-01", time = "23:00")
        val nightTo = plan.stops[2].copy(day = 2, dateKey = "2026-05-02", time = "01:00")
        val afterMidnight = PlaybackPlanBuilder.interpolateClock(nightFrom, nightTo, 0.75)
        assertEquals(2, afterMidnight.day)
        assertEquals("0:30", afterMidnight.time)

        val noTimeFrom = s0.copy(time = null)
        val fallback = PlaybackPlanBuilder.interpolateClock(noTimeFrom, s1, 0.5)
        assertEquals(noTimeFrom.day, fallback.day)
        assertNull(fallback.time)
    }

    @Test
    fun `speed formatting and flight arc fallback behave as specified`() {
        assertEquals("1×", PlaybackSettings.formatSpeedLabel(1.0))
        assertEquals("1.5×", PlaybackSettings.formatSpeedLabel(1.5))
        assertEquals("2×", PlaybackSettings.formatSpeedLabel(2.0))

        val base = samplePlaybackSnapshot()
        val trip = base.trips.first().copy(
            segments = emptyList(),
            straightLegs = listOf(StraightLeg(from = "plc_hz", to = "plc_sh", mode = RouteMode.PLANE)),
        )
        val plan = PlaybackPlanBuilder.buildPlan(trip, base.copy(trips = listOf(trip)), listOf(2026))!!
        assertEquals(RouteMode.PLANE, plan.legs[1].mode)
        assertEquals(33, plan.legs[1].line.coordinates.size) // 32 steps -> 33 points greatCircleArc
    }

    companion object {
        fun samplePlaybackSnapshot(): SpaceSnapshotDTO {
            val base = Fixtures.snapshot("demo", "测试空间")
            val p1 = PlaceDTO(
                id = "plc_hz",
                spaceId = base.space.id,
                name = "西湖断桥（北口）",
                latitude = 30.2587,
                longitude = 120.1510,
                kind = "spot",
                province = "浙江省",
                city = "杭州市",
                district = "西湖区",
                note = "",
                createdBy = Fixtures.userId,
                updatedAt = "2026-05-01T09:00:00.000Z",
            )
            val p2 = PlaceDTO(
                id = "plc_sh",
                spaceId = base.space.id,
                name = "上海外滩",
                latitude = 31.2400,
                longitude = 121.4900,
                kind = "spot",
                province = "上海市",
                city = "上海市",
                district = "黄浦区",
                note = "",
                createdBy = Fixtures.userId,
                updatedAt = "2026-05-02T14:00:00.000Z",
            )
            val m1 = MomentDTO(
                id = "mom_1",
                spaceId = base.space.id,
                tripId = "trp_1",
                placeId = p1.id,
                authorId = Fixtures.userId,
                authorName = "测试用户",
                authorAvatarColor = "#3b82f6",
                kind = MomentKind.MOMENT,
                occurredAt = "2026-05-01T09:00:00+08:00",
                dateKey = "2026-05-01",
                text = "清晨出发去断桥",
                media = listOf(
                    MediaDTO("med_1", "mom_1", "/m/1.jpg", "/m/1_t.jpg", "image/jpeg", 1200, 900, 0),
                    MediaDTO("med_2", "mom_1", "/m/2.jpg", "/m/2_t.jpg", "image/jpeg", 1200, 900, 1),
                ),
                createdAt = "2026-05-01T09:00:00Z",
                updatedAt = "2026-05-01T09:00:00Z",
            )
            val m2 = MomentDTO(
                id = "mom_2",
                spaceId = base.space.id,
                tripId = "trp_1",
                placeId = p1.id,
                authorId = Fixtures.userId,
                authorName = "测试用户",
                authorAvatarColor = "#3b82f6",
                kind = MomentKind.MOMENT,
                occurredAt = "2026-05-01T11:00:00+08:00",
                dateKey = "2026-05-01",
                text = "湖边喝咖啡",
                media = emptyList(),
                createdAt = "2026-05-01T11:00:00Z",
                updatedAt = "2026-05-01T11:00:00Z",
            )
            val m3 = MomentDTO(
                id = "mom_3",
                spaceId = base.space.id,
                tripId = "trp_1",
                placeId = p2.id,
                authorId = Fixtures.userId,
                authorName = "测试用户",
                authorAvatarColor = "#3b82f6",
                kind = MomentKind.MOMENT,
                occurredAt = "2026-05-02T14:00:00+08:00",
                dateKey = "2026-05-02",
                text = "抵达外滩看黄浦江夜景",
                media = listOf(
                    MediaDTO("med_3", "mom_3", "/m/3.jpg", "/m/3_t.jpg", "image/jpeg", 1200, 900, 0),
                ),
                createdAt = "2026-05-02T14:00:00Z",
                updatedAt = "2026-05-02T14:00:00Z",
            )
            val trip = TripDTO(
                id = "trp_1",
                spaceId = base.space.id,
                slug = "hz-sh",
                title = "杭沪双城记",
                startDate = "2026-05-01",
                endDate = "2026-05-02",
                description = "周末自驾两日游",
                color = "#e11d48",
                straightLegs = emptyList(),
                waypoints = listOf(p1.id, p2.id),
                createdBy = Fixtures.userId,
                dayCount = 2,
                placeIds = listOf(p1.id, p2.id),
                momentIds = listOf(m1.id, m2.id, m3.id),
                photoCount = 3,
                drivingKm = 180.0,
                totalKm = 180.0,
                segments = listOf(
                    RouteSegment(
                        fromPlaceId = p1.id,
                        toPlaceId = p2.id,
                        mode = RouteMode.CAR,
                        straight = false,
                        coordinates = listOf(
                            listOf(120.1510, 30.2587),
                            listOf(120.8000, 30.7500),
                            listOf(121.4900, 31.2400),
                        ),
                        distanceKm = 180.0,
                        durationSec = 7200.0,
                    ),
                ),
            )
            return base.copy(
                places = listOf(p1, p2),
                trips = listOf(trip),
                moments = listOf(m1, m2, m3),
            )
        }
    }
}
