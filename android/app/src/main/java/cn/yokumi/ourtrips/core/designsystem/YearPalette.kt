package cn.yokumi.ourtrips.core.designsystem

import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import androidx.compose.ui.graphics.Color
import java.util.Calendar

/** 年份色板（与 Web `MapStage`、iOS `OTTheme.yearPaletteHex` 共用同一组值）。 */
val YearPaletteHex: List<String> = listOf(
    "#3b82f6",
    "#8b5cf6",
    "#f59e0b",
    "#10b981",
    "#ef4444",
    "#06b6d4",
)

/** 年份 → 调色板下标：按可用年份排序后取模。 */
fun hexForYear(year: Int, allYears: List<Int>): String {
    val sorted = allYears.toSortedSet().toList()
    val idx = sorted.indexOf(year).coerceAtLeast(0)
    return YearPaletteHex[idx % YearPaletteHex.size]
}

fun colorForYear(year: Int, allYears: List<Int>): Color =
    parseHexColor(hexForYear(year, allYears), fallback = Color(0xFF3B82F6))

/** 旅程颜色：优先 trip.color，否则按出发年份取色（与 Web `trip.color || yearColor(startYear)` 一致）。 */
fun tripColorHex(trip: TripDTO, allYears: List<Int>): String {
    val hex = trip.color?.trim()?.takeIf { it.isNotEmpty() } ?: return hexForYear(trip.startYear, allYears)
    return hex
}

fun tripColor(trip: TripDTO, allYears: List<Int>): Color =
    parseHexColor(tripColorHex(trip, allYears), fallback = Color(0xFF3B82F6))

/**
 * 地点 pin 的主题色（按到访年份），与 iOS placeYearColor 逐条对应：
 * 选中年份优先（时刻或旅程命中），否则取最近一次时刻年份，其次旅程最大出发年份，最后回退最新年份。
 */
fun placeYearColor(
    placeId: String,
    moments: List<MomentDTO>,
    trips: List<TripDTO>,
    allYears: List<Int>,
    selectedYear: Int? = null,
): Color {
    val momentYears = moments
        .filter { it.placeId == placeId }
        .sortedByDescending { it.occurredAt }
        .mapNotNull { it.dateKey.take(4).toIntOrNull() }

    if (selectedYear != null) {
        if (momentYears.contains(selectedYear)) return colorForYear(selectedYear, allYears)
        val tripCoversSelected = trips.any { trip ->
            val sy = trip.startDate.take(4).toIntOrNull() ?: 0
            val ey = trip.endDate.take(4).toIntOrNull() ?: 0
            trip.placeIds.contains(placeId) && sy <= selectedYear && ey >= selectedYear
        }
        if (tripCoversSelected) return colorForYear(selectedYear, allYears)
    }

    momentYears.firstOrNull()?.let { return colorForYear(it, allYears) }
    val latestTripYear = trips
        .filter { it.placeIds.contains(placeId) }
        .mapNotNull { it.startYear.takeIf { year -> year > 0 } }
        .maxOrNull()
    if (latestTripYear != null) return colorForYear(latestTripYear, allYears)
    val fallbackYear = allYears.maxOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)
    return colorForYear(fallbackYear, allYears)
}
