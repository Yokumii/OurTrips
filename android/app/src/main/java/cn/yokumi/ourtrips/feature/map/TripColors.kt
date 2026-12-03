package cn.yokumi.ourtrips.feature.map

import androidx.compose.ui.graphics.Color
import cn.yokumi.ourtrips.core.designsystem.YearPaletteDefaultColor
import cn.yokumi.ourtrips.core.designsystem.colorForYear
import cn.yokumi.ourtrips.core.designsystem.hexForYear
import cn.yokumi.ourtrips.core.designsystem.parseHexColor
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import java.util.Calendar

/** 旅程颜色：优先 trip.color，否则按出发年份取色（与 Web `trip.color || yearColor(startYear)` 一致）。 */
fun tripColorHex(trip: TripDTO, allYears: List<Int>): String {
    val hex = trip.color?.trim()?.takeIf { it.isNotEmpty() } ?: return hexForYear(trip.startYear, allYears)
    return hex
}

fun tripColor(trip: TripDTO, allYears: List<Int>): Color =
    parseHexColor(tripColorHex(trip, allYears), fallback = YearPaletteDefaultColor)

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
        .mapNotNull { it.year }

    if (selectedYear != null) {
        if (momentYears.contains(selectedYear)) return colorForYear(selectedYear, allYears)
        val tripCoversSelected = trips.any { trip ->
            trip.placeIds.contains(placeId) && trip.coversYear(selectedYear)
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
