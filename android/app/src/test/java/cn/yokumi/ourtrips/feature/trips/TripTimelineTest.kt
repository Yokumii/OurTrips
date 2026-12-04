package cn.yokumi.ourtrips.feature.trips

import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.BillKind
import cn.yokumi.ourtrips.core.model.CostInfo
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.TripDTO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 旅程时间线纯逻辑：账单归属区间、按日合并与同时间戳稳定性、拼图与花销派生。 */
class TripTimelineTest {

    private fun trip(
        id: String = "t1",
        startDate: String = "2026-05-01",
        endDate: String = "2026-05-03",
        momentIds: List<String> = emptyList(),
    ) = TripDTO(
        id = id,
        spaceId = "spc",
        slug = id,
        title = "五一出行",
        startDate = startDate,
        endDate = endDate,
        description = "",
        color = null,
        straightLegs = emptyList(),
        waypoints = emptyList(),
        createdBy = "usr",
        dayCount = 3,
        placeIds = emptyList(),
        momentIds = momentIds,
        photoCount = 0,
        drivingKm = 0.0,
        totalKm = 0.0,
        segments = emptyList(),
    )

    private fun moment(id: String, dateKey: String, occurredAt: String, amount: Double? = null, mediaCount: Int = 0) =
        MomentDTO(
            id = id,
            spaceId = "spc",
            tripId = "t1",
            placeId = null,
            authorId = "usr",
            authorName = "测试",
            authorAvatarColor = "#3b82f6",
            kind = MomentKind.MOMENT,
            occurredAt = occurredAt,
            dateKey = dateKey,
            text = id,
            cost = amount?.let { CostInfo(amount = it, currency = "CNY") },
            media = List(mediaCount) { idx ->
                MediaDTO(
                    id = "$id-media-$idx",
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

    private fun bill(
        id: String,
        tripId: String?,
        dateKey: String,
        occurredAt: String,
        amount: Double = 50.0,
        kind: BillKind = BillKind.EXPENSE,
    ) = BillDTO(
        id = id,
        spaceId = "spc",
        tripId = tripId,
        momentId = null,
        authorId = "usr",
        authorName = "测试",
        authorAvatarColor = "#3b82f6",
        occurredAt = occurredAt,
        dateKey = dateKey,
        kind = kind,
        amount = amount,
        currency = "CNY",
        category = "",
        note = id,
    )

    @Test
    fun `billsForTrip includes explicit trip bills and unattached in-range bills`() {
        val t = trip(id = "t1", startDate = "2026-05-01", endDate = "2026-05-03")
        val allBills = listOf(
            // 显式归属该旅程，即使日期早于出发日（如提前订票）也应纳入。
            bill("b-prebook", tripId = "t1", dateKey = "2026-04-20", occurredAt = "2026-04-20T09:00:00Z"),
            // 未绑定旅程但落在起止闭区间内（含首尾两天）。
            bill("b-start", tripId = null, dateKey = "2026-05-01", occurredAt = "2026-05-01T12:00:00Z"),
            bill("b-end", tripId = null, dateKey = "2026-05-03", occurredAt = "2026-05-03T18:00:00Z"),
            // 区间外未绑定账单：排除。
            bill("b-outside", tripId = null, dateKey = "2026-05-04", occurredAt = "2026-05-04T08:00:00Z"),
            // 明确归属其他旅程、即便日期在区间内：排除。
            bill("b-other", tripId = "t2", dateKey = "2026-05-02", occurredAt = "2026-05-02T10:00:00Z"),
        )

        val matched = TripTimeline.billsForTrip(t, allBills)

        assertEquals(listOf("b-prebook", "b-start", "b-end"), matched.map { it.id })
    }

    @Test
    fun `groupDays merges chronologically and keeps moments before bills on equal timestamps`() {
        val m1 = moment("m1", "2026-05-02", "2026-05-02T10:00:00Z")
        val m2 = moment("m2", "2026-05-01", "2026-05-01T08:00:00Z")
        val bSame = bill("b-same", "t1", "2026-05-02", "2026-05-02T10:00:00Z")
        val bEarly = bill("b-early", "t1", "2026-05-02", "2026-05-02T09:00:00Z")

        val days = TripTimeline.groupDays(listOf(m1, m2), listOf(bSame, bEarly))

        assertEquals(listOf("2026-05-01", "2026-05-02"), days.map { it.dateKey })
        val day2 = days[1].items
        assertEquals(3, day2.size)
        assertEquals("b-early", (day2[0] as TimelineItem.Bill).bill.id)
        // 同时间戳 10:00:00Z 保持稳定序：时刻在前、账单在后。
        assertEquals("m1", (day2[1] as TimelineItem.Moment).moment.id)
        assertEquals("b-same", (day2[2] as TimelineItem.Bill).bill.id)
    }

    @Test
    fun `build resolves moments collage cap spending and grouped days`() {
        val mLate = moment("m2", "2026-05-02", "2026-05-02T15:00:00Z", amount = 80.0, mediaCount = 4)
        val mEarly = moment("m1", "2026-05-01", "2026-05-01T10:00:00Z", amount = 20.0, mediaCount = 4)
        val t = trip(momentIds = listOf("m2", "missing", "m1"))
        val bills = listOf(
            bill("b1", "t1", "2026-05-01", "2026-05-01T12:00:00Z", amount = 100.0),
            bill("b2", "t1", "2026-05-02", "2026-05-02T16:00:00Z", amount = 30.0, kind = BillKind.REFUND),
        )

        val result = TripTimeline.build(
            trip = t,
            momentsById = mapOf("m1" to mEarly, "m2" to mLate),
            allBills = bills,
        )

        assertEquals(listOf("m1", "m2"), result.moments.map { it.id })
        assertEquals(6, result.collage.size)
        assertEquals("m1-media-0", result.collage.first().id)
        assertEquals(170.0, result.spending.single().total, 1e-9)
        assertEquals(listOf("2026-05-01", "2026-05-02"), result.days.map { it.dateKey })
    }

    @Test
    fun `empty moments and bills yield empty timeline`() {
        val result = TripTimeline.build(trip(), emptyMap(), emptyList())

        assertTrue(result.moments.isEmpty())
        assertTrue(result.bills.isEmpty())
        assertTrue(result.collage.isEmpty())
        assertTrue(result.spending.isEmpty())
        assertTrue(result.days.isEmpty())
    }
}
