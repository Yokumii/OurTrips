package cn.yokumi.ourtrips.core.ui

import androidx.compose.ui.graphics.Color
import cn.yokumi.ourtrips.core.designsystem.YearPaletteDefaultColor
import cn.yokumi.ourtrips.core.designsystem.hexForYear
import cn.yokumi.ourtrips.core.designsystem.parseHexColor
import cn.yokumi.ourtrips.core.model.TripDTO

/** 旅程颜色：优先 `trip.color`，否则按出发年份取色（与 Web `trip.color || yearColor(startYear)` 一致）。 */
fun tripColorHex(trip: TripDTO, allYears: List<Int>): String =
    trip.color?.trim()?.takeIf { it.isNotEmpty() } ?: hexForYear(trip.startYear, allYears)

fun tripColor(trip: TripDTO, allYears: List<Int>): Color =
    parseHexColor(tripColorHex(trip, allYears), fallback = YearPaletteDefaultColor)
