package cn.yokumi.ourtrips.core.text

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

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

    private fun isChinese(locale: Locale): Boolean = locale.language == "zh"

    /** `2026-05-02` → 「5 月 2 日」；[includeYear] 时带年份。 */
    fun formatDate(
        dateKey: String,
        includeYear: Boolean = false,
        locale: Locale = Locale.getDefault(),
    ): String {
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
    fun formatDateRange(
        startDate: String,
        endDate: String,
        locale: Locale = Locale.getDefault(),
    ): String {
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

    private fun parseDateKeyGmt(dateKey: String): Calendar? {
        val parts = dateKey.split("-").mapNotNull { it.toIntOrNull() }
        if (parts.size != 3) return null
        return Calendar.getInstance(TimeZone.getTimeZone("GMT")).apply {
            clear()
            set(parts[0], parts[1] - 1, parts[2])
        }
    }
}
