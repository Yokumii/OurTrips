package cn.yokumi.ourtrips.feature.calendar

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** 中国法定节假日名称标识，由 UI 层映射为中英文资源文案。 */
internal enum class ChinaHoliday {
    NEW_YEAR,
    SPRING_FESTIVAL,
    QINGMING,
    LABOR_DAY,
    DRAGON_BOAT,
    MID_AUTUMN,
    NATIONAL_DAY,
}

/** 放假或调休上班类型。 */
internal enum class ChinaCalendarDayKind {
    DAY_OFF,
    WORKDAY,
}

/** 单个日期对应的节假日 / 调休信息。 */
internal data class ChinaCalendarDay(val kind: ChinaCalendarDayKind, val holidays: List<ChinaHoliday>)

/**
 * 中国法定节假日与调休上班查询表（2023–2026），数据与 Web `china-calendar.ts` 及 iOS 保持同步。
 */
internal object ChinaCalendar {

    private data class HolidayPeriod(
        val holidays: List<ChinaHoliday>,
        val start: String,
        val end: String,
        val workdays: List<String> = emptyList(),
    )

    private val periods: List<HolidayPeriod> = listOf(
        // 2023
        HolidayPeriod(listOf(ChinaHoliday.NEW_YEAR), "2022-12-31", "2023-01-02"),
        HolidayPeriod(
            listOf(ChinaHoliday.SPRING_FESTIVAL),
            "2023-01-21",
            "2023-01-27",
            listOf("2023-01-28", "2023-01-29"),
        ),
        HolidayPeriod(listOf(ChinaHoliday.QINGMING), "2023-04-05", "2023-04-05"),
        HolidayPeriod(
            listOf(ChinaHoliday.LABOR_DAY),
            "2023-04-29",
            "2023-05-03",
            listOf("2023-04-23", "2023-05-06"),
        ),
        HolidayPeriod(
            listOf(ChinaHoliday.DRAGON_BOAT),
            "2023-06-22",
            "2023-06-24",
            listOf("2023-06-25"),
        ),
        HolidayPeriod(
            listOf(ChinaHoliday.MID_AUTUMN, ChinaHoliday.NATIONAL_DAY),
            "2023-09-29",
            "2023-10-06",
            listOf("2023-10-07", "2023-10-08"),
        ),
        // 2024
        HolidayPeriod(listOf(ChinaHoliday.NEW_YEAR), "2023-12-30", "2024-01-01"),
        HolidayPeriod(
            listOf(ChinaHoliday.SPRING_FESTIVAL),
            "2024-02-10",
            "2024-02-17",
            listOf("2024-02-04", "2024-02-18"),
        ),
        HolidayPeriod(
            listOf(ChinaHoliday.QINGMING),
            "2024-04-04",
            "2024-04-06",
            listOf("2024-04-07"),
        ),
        HolidayPeriod(
            listOf(ChinaHoliday.LABOR_DAY),
            "2024-05-01",
            "2024-05-05",
            listOf("2024-04-28", "2024-05-11"),
        ),
        HolidayPeriod(listOf(ChinaHoliday.DRAGON_BOAT), "2024-06-08", "2024-06-10"),
        HolidayPeriod(
            listOf(ChinaHoliday.MID_AUTUMN),
            "2024-09-15",
            "2024-09-17",
            listOf("2024-09-14"),
        ),
        HolidayPeriod(
            listOf(ChinaHoliday.NATIONAL_DAY),
            "2024-10-01",
            "2024-10-07",
            listOf("2024-09-29", "2024-10-12"),
        ),
        // 2025
        HolidayPeriod(listOf(ChinaHoliday.NEW_YEAR), "2025-01-01", "2025-01-01"),
        HolidayPeriod(
            listOf(ChinaHoliday.SPRING_FESTIVAL),
            "2025-01-28",
            "2025-02-04",
            listOf("2025-01-26", "2025-02-08"),
        ),
        HolidayPeriod(listOf(ChinaHoliday.QINGMING), "2025-04-04", "2025-04-06"),
        HolidayPeriod(
            listOf(ChinaHoliday.LABOR_DAY),
            "2025-05-01",
            "2025-05-05",
            listOf("2025-04-27"),
        ),
        HolidayPeriod(listOf(ChinaHoliday.DRAGON_BOAT), "2025-05-31", "2025-06-02"),
        HolidayPeriod(
            listOf(ChinaHoliday.NATIONAL_DAY, ChinaHoliday.MID_AUTUMN),
            "2025-10-01",
            "2025-10-08",
            listOf("2025-09-28", "2025-10-11"),
        ),
        // 2026
        HolidayPeriod(
            listOf(ChinaHoliday.NEW_YEAR),
            "2026-01-01",
            "2026-01-03",
            listOf("2026-01-04"),
        ),
        HolidayPeriod(
            listOf(ChinaHoliday.SPRING_FESTIVAL),
            "2026-02-15",
            "2026-02-23",
            listOf("2026-02-14", "2026-02-28"),
        ),
        HolidayPeriod(listOf(ChinaHoliday.QINGMING), "2026-04-04", "2026-04-06"),
        HolidayPeriod(
            listOf(ChinaHoliday.LABOR_DAY),
            "2026-05-01",
            "2026-05-05",
            listOf("2026-05-09"),
        ),
        HolidayPeriod(listOf(ChinaHoliday.DRAGON_BOAT), "2026-06-19", "2026-06-21"),
        HolidayPeriod(listOf(ChinaHoliday.MID_AUTUMN), "2026-09-25", "2026-09-27"),
        HolidayPeriod(
            listOf(ChinaHoliday.NATIONAL_DAY),
            "2026-10-01",
            "2026-10-07",
            listOf("2026-09-20", "2026-10-10"),
        ),
    )

    private val lookup: Map<String, ChinaCalendarDay> by lazy { buildLookup() }

    /** 查询指定 `yyyy-MM-dd` 对应的节假日或调休信息，非特殊日期返回 null。 */
    fun dayFor(dateKey: String): ChinaCalendarDay? = lookup[dateKey]

    private fun buildLookup(): Map<String, ChinaCalendarDay> {
        val result = HashMap<String, ChinaCalendarDay>()
        for (period in periods) {
            val dayOff = ChinaCalendarDay(ChinaCalendarDayKind.DAY_OFF, period.holidays)
            for (dateKey in expandDateRange(period.start, period.end)) {
                check(!result.containsKey(dateKey)) { "Conflicting holiday schedule for $dateKey" }
                result[dateKey] = dayOff
            }
            val workday = ChinaCalendarDay(ChinaCalendarDayKind.WORKDAY, period.holidays)
            for (dateKey in period.workdays) {
                check(!result.containsKey(dateKey)) { "Conflicting holiday schedule for $dateKey" }
                result[dateKey] = workday
            }
        }
        return result
    }

    private fun expandDateRange(start: String, end: String): List<String> {
        val startCal = parseGmtCalendar(start) ?: return emptyList()
        val endCal = parseGmtCalendar(end) ?: return emptyList()
        val keys = mutableListOf<String>()
        while (!startCal.after(endCal)) {
            keys.add(formatCalendarKey(startCal))
            startCal.add(Calendar.DAY_OF_MONTH, 1)
        }
        return keys
    }

    private fun parseGmtCalendar(dateKey: String): Calendar? {
        val parts = dateKey.split("-").mapNotNull { it.toIntOrNull() }
        if (parts.size != 3) return null
        return Calendar.getInstance(TimeZone.getTimeZone("GMT")).apply {
            clear()
            set(parts[0], parts[1] - 1, parts[2])
        }
    }

    private fun formatCalendarKey(calendar: Calendar): String = String.format(
        Locale.ROOT,
        "%04d-%02d-%02d",
        calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH) + 1,
        calendar.get(Calendar.DAY_OF_MONTH),
    )
}
