package cn.yokumi.ourtrips.feature.calendar

import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.BillKind
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceRole
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.SpaceType
import cn.yokumi.ourtrips.core.model.TripDTO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 日历纯逻辑：跨年游标步进、周一优先网格、活跃日导航与年份汇总。 */
class CalendarModelTest {

    private fun snapshot(
        moments: List<MomentDTO> = emptyList(),
        bills: List<BillDTO> = emptyList(),
        trips: List<TripDTO> = emptyList(),
    ) = SpaceSnapshotDTO(
        space = SpaceDTO(
            id = "spc",
            slug = "demo",
            name = "Demo",
            type = SpaceType.PERSONAL,
            description = "",
            role = SpaceRole.OWNER,
            memberCount = 1,
            hasMapboxToken = false,
            createdAt = "2026-01-01T00:00:00Z",
        ),
        effectiveMapboxToken = "",
        members = emptyList(),
        places = emptyList(),
        trips = trips,
        moments = moments,
        bills = bills,
    )

    private fun moment(id: String, dateKey: String, occurredAt: String, mediaCount: Int = 0) = MomentDTO(
        id = id,
        spaceId = "spc",
        authorId = "usr",
        authorName = "测试",
        authorAvatarColor = "#3b82f6",
        kind = MomentKind.MOMENT,
        occurredAt = occurredAt,
        dateKey = dateKey,
        text = id,
        media = List(mediaCount) { idx ->
            MediaDTO(
                id = "$id-m-$idx",
                momentId = id,
                url = "/media/$id-$idx.jpg",
                thumbUrl = "/media/$id-$idx-thumb.jpg",
                mimeType = "image/jpeg",
                sortOrder = idx,
            )
        },
        createdAt = occurredAt,
        updatedAt = occurredAt,
    )

    private fun bill(id: String, dateKey: String, occurredAt: String) = BillDTO(
        id = id,
        spaceId = "spc",
        authorId = "usr",
        authorName = "测试",
        authorAvatarColor = "#3b82f6",
        occurredAt = occurredAt,
        dateKey = dateKey,
        kind = BillKind.EXPENSE,
        amount = 42.0,
        currency = "CNY",
        category = "餐饮",
        note = id,
    )

    private fun trip(id: String, startDate: String, endDate: String) = TripDTO(
        id = id,
        spaceId = "spc",
        slug = id,
        title = "旅程 $id",
        startDate = startDate,
        endDate = endDate,
        description = "",
        straightLegs = emptyList(),
        waypoints = emptyList(),
        createdBy = "usr",
        dayCount = 3,
        placeIds = emptyList(),
        momentIds = emptyList(),
        photoCount = 0,
        drivingKm = 0.0,
        totalKm = 0.0,
        segments = emptyList(),
    )

    @Test
    fun `YearMonthCursor steps cleanly across year boundaries`() {
        assertEquals(YearMonthCursor(2027, 1), YearMonthCursor(2026, 12).stepMonths(1))
        assertEquals(YearMonthCursor(2025, 12), YearMonthCursor(2026, 1).stepMonths(-1))
        assertEquals(YearMonthCursor(2024, 11), YearMonthCursor(2026, 1).stepMonths(-14))
        assertEquals("2026-05", YearMonthCursor(2026, 5).monthKey)
        assertEquals(YearMonthCursor(2026, 5), YearMonthCursor.fromDateKey("2026-05-19"))
        assertNull(YearMonthCursor.fromDateKey("invalid"))
    }

    @Test
    fun `buildMonthSlots pads Monday-first grid and handles leap February`() {
        // 2024-02-01 是周四 → 前置 3 个留白；2024 闰年有 29 天 → 3+29=32 → 尾部补 3 个留白 = 35 格。
        val emptyData = CalendarModel.index(snapshot())
        val feb2024 = CalendarModel.buildMonthSlots(YearMonthCursor(2024, 2), emptyData)

        assertEquals(35, feb2024.size)
        assertEquals(3, feb2024.takeWhile { it is CalendarGridSlot.Blank }.size)
        val days = feb2024.filterIsInstance<CalendarGridSlot.Day>()
        assertEquals(29, days.size)
        assertEquals("2024-02-01", days.first().dateKey)
        assertEquals("2024-02-29", days.last().dateKey)

        // 2026-02-01 是周日 → 前置 6 个留白；平年 28 天 → 6+28=34 → 尾部补 1 个留白 = 35 格。
        val feb2026 = CalendarModel.buildMonthSlots(YearMonthCursor(2026, 2), emptyData)
        assertEquals(35, feb2026.size)
        assertEquals(6, feb2026.takeWhile { it is CalendarGridSlot.Blank }.size)
        assertEquals(28, feb2026.filterIsInstance<CalendarGridSlot.Day>().size)
    }

    @Test
    fun `index and buildMonthSlots attach sorted items thumb media and holidays`() {
        val mLate = moment("m2", "2026-05-01", "2026-05-01T18:00:00Z", mediaCount = 2)
        val mEarly = moment("m1", "2026-05-01", "2026-05-01T09:00:00Z", mediaCount = 0)
        val bOnly = bill("b1", "2026-05-09", "2026-05-09T12:00:00Z")

        val data = CalendarModel.index(snapshot(moments = listOf(mLate, mEarly), bills = listOf(bOnly)))
        assertEquals(YearMonthCursor(2026, 5), CalendarModel.initialCursor(data, todayKey = "2026-12-04"))
        assertEquals(setOf("2026-05"), data.activeMonthKeys)

        val slots = CalendarModel.buildMonthSlots(YearMonthCursor(2026, 5), data)
        val activeDays = CalendarModel.activeDaysInMonth(slots)
        // 当月活跃日按日期倒序排列。
        assertEquals(listOf("2026-05-09", "2026-05-01"), activeDays.map { it.dateKey })

        val may1 = activeDays.last()
        assertEquals(listOf("m1", "m2"), may1.moments.map { it.id })
        assertEquals("m2-m-0", may1.thumbMedia?.id)
        assertEquals(ChinaCalendarDayKind.DAY_OFF, may1.chinaDay?.kind)

        val may9 = activeDays.first()
        assertTrue(may9.hasActivity)
        assertEquals(ChinaCalendarDayKind.WORKDAY, may9.chinaDay?.kind)
    }

    @Test
    fun `initialCursor falls back to today when snapshot has no records`() {
        val data = CalendarModel.index(snapshot())
        assertEquals(YearMonthCursor(2026, 12), CalendarModel.initialCursor(data, todayKey = "2026-12-04"))
    }

    @Test
    fun `dayDetail resolves matching trip and prev or next active dates across months`() {
        val m1 = moment("m1", "2026-04-30", "2026-04-30T10:00:00Z")
        val m2 = moment("m2", "2026-05-02", "2026-05-02T10:00:00Z")
        val b3 = bill("b3", "2026-06-01", "2026-06-01T10:00:00Z")
        val trips = listOf(trip("t1", "2026-05-01", "2026-05-05"))

        val data = CalendarModel.index(snapshot(moments = listOf(m1, m2), bills = listOf(b3), trips = trips))

        val may2 = CalendarModel.dayDetail("2026-05-02", data, trips)
        assertEquals("t1", may2.trip?.id)
        assertEquals("2026-04-30", may2.prevActiveDateKey)
        assertEquals("2026-06-01", may2.nextActiveDateKey)

        // 选中空白日也能前后跳转到最近的活跃日期。
        val may3 = CalendarModel.dayDetail("2026-05-03", data, trips)
        assertEquals("t1", may3.trip?.id)
        assertEquals("2026-05-02", may3.prevActiveDateKey)
        assertEquals("2026-06-01", may3.nextActiveDateKey)
    }

    @Test
    fun `pickerYears merges cursor today available and bill-only years descending`() {
        val data = CalendarModel.index(
            snapshot(bills = listOf(bill("b-old", "2023-08-10", "2023-08-10T10:00:00Z"))),
        )
        val years = CalendarModel.pickerYears(
            cursorYear = 2025,
            todayYear = 2026,
            availableYears = listOf(2024),
            data = data,
        )
        assertEquals(listOf(2026, 2025, 2024, 2023), years)
    }
}
