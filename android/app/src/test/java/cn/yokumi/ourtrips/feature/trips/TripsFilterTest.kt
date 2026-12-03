package cn.yokumi.ourtrips.feature.trips

import cn.yokumi.ourtrips.core.model.TripDTO
import org.junit.Assert.assertEquals
import org.junit.Test

/** 旅程列表的过滤与分组规则。 */
class TripsFilterTest {

    private fun trip(id: String, startDate: String, endDate: String = startDate, title: String = id, description: String = "") =
        TripDTO(
            id = id,
            spaceId = "spc",
            slug = id,
            title = title,
            startDate = startDate,
            endDate = endDate,
            description = description,
            color = null,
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

    private val trips = listOf(
        trip("spring", "2025-04-01", "2025-04-05", title = "春日赏花"),
        trip("winter", "2025-12-30", "2026-01-02", title = "跨年行", description = "去看雪 Snow"),
        trip("summer", "2026-07-10", title = "夏夜海边"),
    )

    @Test
    fun `year filter keeps trips covering that year`() {
        val filtered = TripsFilter.filter(trips, selectedYear = 2026, query = "")
        assertEquals(listOf("winter", "summer"), filtered.map { it.id })
    }

    @Test
    fun `year filter excludes malformed dates and keeps multi-year spans`() {
        val extended = trips + listOf(
            trip("multi", "2024-12-30", "2026-01-02", title = "多年行"),
            trip("bad", "未知", "未知", title = "异常日期"),
        )
        val filtered2025 = TripsFilter.filter(extended, selectedYear = 2025, query = "")
        assertEquals(listOf("spring", "winter", "multi"), filtered2025.map { it.id })
    }

    @Test
    fun `search matches title and description case insensitively`() {
        assertEquals(listOf("spring"), TripsFilter.filter(trips, null, "春日").map { it.id })
        assertEquals(listOf("winter"), TripsFilter.filter(trips, null, "去看雪").map { it.id })
        assertEquals(listOf("winter"), TripsFilter.filter(trips, null, "snow").map { it.id })
        assertEquals(listOf("summer"), TripsFilter.filter(trips, null, "海边").map { it.id })
        assertEquals(0, TripsFilter.filter(trips, null, "沙漠").size)
    }

    @Test
    fun `combined year and search narrow together`() {
        val filtered = TripsFilter.filter(trips, selectedYear = 2025, query = "跨年")
        assertEquals(listOf("winter"), filtered.map { it.id })
    }

    @Test
    fun `groups sort by year descending`() {
        val groups = TripsFilter.groupByYear(trips)
        assertEquals(listOf("2026", "2025"), groups.map { it.first })
        assertEquals(2, groups.first { it.first == "2025" }.second.size)
    }
}
