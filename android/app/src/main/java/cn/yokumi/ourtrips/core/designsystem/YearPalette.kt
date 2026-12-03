package cn.yokumi.ourtrips.core.designsystem

import androidx.compose.ui.graphics.Color

/** 年份色板与雾效点亮共用的默认主蓝（与 `YearPaletteHex[0]` 同源）。 */
val YearPaletteDefaultColor: Color = Color(0xFF3B82F6)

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
    parseHexColor(hexForYear(year, allYears), fallback = YearPaletteDefaultColor)
