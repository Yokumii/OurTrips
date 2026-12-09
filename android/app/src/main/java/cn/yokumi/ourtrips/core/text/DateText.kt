package cn.yokumi.ourtrips.core.text

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/**
 * 旅程相关的日期与时间文案：
 * 按 App 语言输出中文（默认）或英文格式，`dateKey` 为 `yyyy-MM-dd`、
 * `occurredAt` 为 ISO 时间戳；无法解析时原样返回输入。
 */
object DateText {

    private val englishShortMonths = listOf(
        "", "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
    )

    private val weekdayShortZh = listOf("", "周日", "周一", "周二", "周三", "周四", "周五", "周六")

    private val weekdayShortEn = listOf("", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

    private val weekdayColumnsZh = listOf("一", "二", "三", "四", "五", "六", "日")

    private val weekdayColumnsEn = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    private fun isChinese(locale: Locale): Boolean = locale.language == "zh"

    /** 周一到周日的日历列头。 */
    fun weekdayColumnHeaders(locale: Locale = Locale.getDefault()): List<String> =
        if (isChinese(locale)) weekdayColumnsZh else weekdayColumnsEn

    /** `(2026, 5)` → 「2026 年 5 月」 / 「May 2026」。 */
    fun formatMonthYear(year: Int, month: Int, locale: Locale = Locale.getDefault()): String = if (isChinese(locale)) {
        "$year 年 $month 月"
    } else {
        val monthName = englishShortMonths.getOrNull(month) ?: month.toString()
        "$monthName $year"
    }

    /** `5` → 「5 月」 / 「May」。 */
    fun formatMonthLabel(month: Int, locale: Locale = Locale.getDefault()): String = if (isChinese(locale)) {
        "$month 月"
    } else {
        englishShortMonths.getOrNull(month) ?: month.toString()
    }

    /** 紧凑月份文案：`1` → 「1月」 / 「Jan」（用于 365 天日历墙等窄槽位）。 */
    fun formatMonthCompact(month: Int, locale: Locale = Locale.getDefault()): String = if (isChinese(locale)) {
        "${month}月"
    } else {
        englishShortMonths.getOrNull(month) ?: month.toString()
    }

    /** 按指定时区与时间戳格式化本地日期键 `yyyy-MM-dd`。 */
    fun todayKey(timeZone: TimeZone = TimeZone.getDefault(), nowMillis: Long = System.currentTimeMillis()): String {
        val calendar = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH) + 1
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.ROOT, "%04d-%02d-%02d", year, month, day)
    }

    /** `2026-05-02` → 「5 月 2 日」；[includeYear] 时带年份。 */
    fun formatDate(dateKey: String, includeYear: Boolean = false, locale: Locale = Locale.getDefault()): String {
        val parts = dateKey.split("-").mapNotNull { it.toIntOrNull() }
        if (parts.size != 3) return dateKey
        return if (isChinese(locale)) {
            if (includeYear) "${parts[0]} 年 ${parts[1]} 月 ${parts[2]} 日" else "${parts[1]} 月 ${parts[2]} 日"
        } else {
            val month = englishShortMonths.getOrNull(parts[1]) ?: parts[1].toString()
            if (includeYear) "$month ${parts[2]}, ${parts[0]}" else "$month ${parts[2]}"
        }
    }

    /** 日期区间：同年同月 / 同年 / 跨年各有中文格式（与 iOS formatDateRangeZh 分支一致）。 */
    fun formatDateRange(startDate: String, endDate: String, locale: Locale = Locale.getDefault()): String {
        val s = startDate.split("-").mapNotNull { it.toIntOrNull() }
        val e = endDate.split("-").mapNotNull { it.toIntOrNull() }
        if (s.size != 3) return startDate
        if (isChinese(locale)) {
            if (startDate == endDate) return "${s[0]} 年 ${s[1]} 月 ${s[2]} 日"
            if (e.size != 3) return startDate
            return when {
                s[0] == e[0] && s[1] == e[1] -> "${s[0]} 年 ${s[1]} 月 ${s[2]}–${e[2]} 日"
                s[0] == e[0] -> "${s[0]} 年 ${s[1]} 月 ${s[2]} 日 – ${e[1]} 月 ${e[2]} 日"
                else -> "${s[0]}.${s[1]}.${s[2]} – ${e[0]}.${e[1]}.${e[2]}"
            }
        }
        val sm = englishShortMonths.getOrNull(s[1]) ?: s[1].toString()
        if (startDate == endDate) return "$sm ${s[2]}, ${s[0]}"
        if (e.size != 3) return startDate
        val em = englishShortMonths.getOrNull(e[1]) ?: e[1].toString()
        return if (s[0] == e[0]) "$sm ${s[2]} – $em ${e[2]}, ${s[0]}" else "$sm ${s[2]}, ${s[0]} – $em ${e[2]}, ${e[0]}"
    }

    /** `2026-05-02` → 「周六」；按 GMT 解析（与 iOS 一致，避免时区漂移）。 */
    fun weekday(dateKey: String, locale: Locale = Locale.getDefault()): String {
        val calendar = parseDateKeyGmt(dateKey) ?: return ""
        val weekday = calendar.get(Calendar.DAY_OF_WEEK)
        val labels = if (isChinese(locale)) weekdayShortZh else weekdayShortEn
        return labels.getOrNull(weekday) ?: ""
    }

    /** ISO 时间戳 → `HH:mm`。 */
    fun formatTimeHm(occurredAt: String): String {
        val tIndex = occurredAt.indexOf('T')
        if (tIndex < 0) return ""
        val afterT = occurredAt.substring(tIndex + 1)
        if (afterT.length < 5) return ""
        return afterT.take(5)
    }

    /** GMT 下某年某月的自然天数（28–31），用于 365 天日历墙等年份网格。 */
    fun daysInMonth(year: Int, month: Int): Int {
        if (month !in 1..12) return 30
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("GMT")).apply {
            clear()
            set(year, month - 1, 1)
        }
        return calendar.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    /** 按 GMT 严格解析 `yyyy-MM-dd` 为自 1970-01-01 起的整天数，避免夏令时与时区漂移。 */
    fun parseDateKeyEpochDay(dateKey: String): Long? {
        val calendar = parseDateKeyGmt(dateKey) ?: return null
        return Math.floorDiv(calendar.timeInMillis, MILLIS_PER_DAY)
    }

    /** 计算两个 `yyyy-MM-dd` 在 GMT 下的自然日差（`end - start`）；任一无法解析时返回 null。 */
    fun daysBetween(startDateKey: String, endDateKey: String): Int? {
        val startDay = parseDateKeyEpochDay(startDateKey) ?: return null
        val endDay = parseDateKeyEpochDay(endDateKey) ?: return null
        return (endDay - startDay).toInt()
    }

    /** 相对于旅程首日 [startDate] 的 1-based 天数（`dateKey` 早于首日或解析失败时返回 1，对齐 iOS `tripDayNumber`）。 */
    fun tripDayNumber(dateKey: String, startDate: String): Int {
        val diff = daysBetween(startDateKey = startDate, endDateKey = dateKey) ?: return 1
        return (diff + 1).coerceAtLeast(1)
    }

    /** 在 GMT 下对 `yyyy-MM-dd` 偏移 [offsetDays] 天并输出新的 `yyyy-MM-dd`。 */
    fun addDays(dateKey: String, offsetDays: Int): String? {
        val calendar = parseDateKeyGmt(dateKey) ?: return null
        calendar.add(Calendar.DAY_OF_MONTH, offsetDays)
        return String.format(
            Locale.ROOT,
            "%04d-%02d-%02d",
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH),
        )
    }

    /** 将本地日期时间格式化为带时区偏移的 ISO-8601 字符串（如 `2026-05-02T14:30:00+08:00`，对齐 iOS `isoWithLocalOffset`）。 */
    fun formatIsoWithLocalOffset(
        dateKey: String,
        hour: Int,
        minute: Int,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        val parts = dateKey.split("-").mapNotNull { it.toIntOrNull() }
        val year = parts.getOrNull(0) ?: 2026
        val month = (parts.getOrNull(1) ?: 1).coerceIn(1, 12)
        val day = (parts.getOrNull(2) ?: 1).coerceIn(1, 31)
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)

        val cal = Calendar.getInstance(timeZone).apply {
            clear()
            set(year, month - 1, day, safeHour, safeMinute, 0)
        }
        val offsetMillis = timeZone.getOffset(cal.timeInMillis)
        val offsetSign = if (offsetMillis >= 0) "+" else "-"
        val totalMinutes = abs(offsetMillis) / 60_000
        val offsetHours = totalMinutes / 60
        val offsetMins = totalMinutes % 60
        return String.format(
            Locale.ROOT,
            "%04d-%02d-%02dT%02d:%02d:00%s%02d:%02d",
            year,
            month,
            day,
            safeHour,
            safeMinute,
            offsetSign,
            offsetHours,
            offsetMins,
        )
    }

    /** 返回当前本地时区的 `(hour, minute)`。 */
    fun currentLocalHourMinute(
        timeZone: TimeZone = TimeZone.getDefault(),
        nowMillis: Long = System.currentTimeMillis(),
    ): Pair<Int, Int> {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        return cal.get(Calendar.HOUR_OF_DAY) to cal.get(Calendar.MINUTE)
    }

    private const val MILLIS_PER_DAY = 86_400_000L

    private fun parseDateKeyGmt(dateKey: String): Calendar? {
        val parts = dateKey.split("-").mapNotNull { it.toIntOrNull() }
        if (parts.size != 3) return null
        val year = parts[0]
        val month = parts[1]
        val day = parts[2]
        if (month !in 1..12 || day !in 1..31) return null
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("GMT")).apply {
            isLenient = false
            clear()
            set(year, month - 1, day)
        }
        return runCatching {
            calendar.timeInMillis
            calendar
        }.getOrNull()
    }
}
