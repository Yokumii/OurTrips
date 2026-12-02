package cn.yokumi.ourtrips.feature.trips

import cn.yokumi.ourtrips.core.model.TripDTO

/** 旅程列表的过滤与分组。 */
object TripsFilter {

    /** 按选中年份（旅程区间覆盖该年）与搜索词（标题/简介大小写不敏感）过滤。 */
    fun filter(
        trips: List<TripDTO>,
        selectedYear: Int?,
        query: String,
    ): List<TripDTO> {
        val trimmed = query.trim()
        return trips.filter { trip ->
            if (selectedYear != null) {
                val sy = trip.startDate.take(4).toIntOrNull() ?: 0
                val ey = trip.endDate.take(4).toIntOrNull() ?: 0
                if (!(sy <= selectedYear && ey >= selectedYear)) return@filter false
            }
            if (trimmed.isNotEmpty()) {
                val q = trimmed.lowercase()
                trip.title.lowercase().contains(q) || trip.description.lowercase().contains(q)
            } else {
                true
            }
        }
    }

    /** 按出发年份分组，年份从新到旧。 */
    fun groupByYear(trips: List<TripDTO>): List<Pair<String, List<TripDTO>>> =
        trips
            .groupBy { it.startDate.take(4) }
            .map { (year, group) -> year to group }
            .sortedByDescending { it.first }
}
