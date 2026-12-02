package cn.yokumi.ourtrips.core.geo

import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.BillKind
import cn.yokumi.ourtrips.core.model.MomentDTO
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/**
 * 旅程相关的日期与货币文案：
 * 按 App 语言输出中文（默认）或英文格式，`dateKey` 为 `yyyy-MM-dd`、
 * `occurredAt` 为 ISO 时间戳；无法解析时原样返回输入。
 */
object TripText {

    private val englishShortMonths = listOf(
        "", "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
    )

    private val weekdayShortZh = listOf("", "周日", "周一", "周二", "周三", "周四", "周五", "周六")

    private val weekdayShortEn = listOf("", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

    private val isChinese: Boolean
        get() = Locale.getDefault().language == "zh"

    /** `2026-05-02` → 「5 月 2 日」；[includeYear] 时带年份。 */
    fun formatDate(dateKey: String, includeYear: Boolean = false): String {
        val parts = dateKey.split("-").mapNotNull { it.toIntOrNull() }
        if (parts.size != 3) return dateKey
        return if (isChinese) {
            if (includeYear) "${parts[0]} 年 ${parts[1]} 月 ${parts[2]} 日" else "${parts[1]} 月 ${parts[2]} 日"
        } else {
            val month = englishShortMonths.getOrNull(parts[1]) ?: parts[1].toString()
            if (includeYear) "$month ${parts[2]}, ${parts[0]}" else "$month ${parts[2]}"
        }
    }

    /** 日期区间：同年同月 / 同年 / 跨年各有中文格式（与 iOS formatDateRangeZh 分支一致）。 */
    fun formatDateRange(startDate: String, endDate: String): String {
        val s = startDate.split("-").mapNotNull { it.toIntOrNull() }
        val e = endDate.split("-").mapNotNull { it.toIntOrNull() }
        if (s.size != 3) return startDate
        if (isChinese) {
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
    fun weekday(dateKey: String): String {
        val calendar = parseDateKeyGmt(dateKey) ?: return ""
        val weekday = calendar.get(Calendar.DAY_OF_WEEK)
        val labels = if (isChinese) weekdayShortZh else weekdayShortEn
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

    // ---- 货币（与 Web/iOS 的统一聚合规则一致） ----

    /** 归一化币种别名（`RMB`/`¥`/空 → `CNY`）。 */
    fun normalizeCurrency(raw: String?): String {
        val cleaned = raw.orEmpty().trim().uppercase(Locale.ROOT)
        return if (cleaned.isEmpty() || cleaned == "RMB" || cleaned == "¥" || cleaned == "￥") "CNY" else cleaned
    }

    /** `1234.5` → 「¥1,234.5」；整数金额不带小数位。 */
    fun formatCurrency(amount: Double, currency: String = "CNY"): String {
        val normalized = normalizeCurrency(currency)
        val symbols = mapOf(
            "CNY" to "¥",
            "USD" to "$",
            "EUR" to "€",
            "JPY" to "¥",
            "HKD" to "HK$",
            "GBP" to "£",
            "KRW" to "₩",
        )
        val symbol = symbols[normalized] ?: "$normalized "
        val isInt = abs(amount - amount.toLong()) < 0.001
        val formatted = if (isInt) {
            "%,d".format(Locale.ROOT, amount.toLong())
        } else {
            String.format(Locale.ROOT, "%,.1f", amount)
        }
        return symbol + formatted
    }

    private fun parseDateKeyGmt(dateKey: String): Calendar? {
        val parts = dateKey.split("-").mapNotNull { it.toIntOrNull() }
        if (parts.size != 3) return null
        return Calendar.getInstance(java.util.TimeZone.getTimeZone("GMT")).apply {
            clear()
            set(parts[0], parts[1] - 1, parts[2])
        }
    }
}

/** 旅程花销聚合（含时刻内嵌花费与账单，退款为负向），排序规则与 iOS 一致：CNY 优先、金额降序。 */
object SpendingMath {

    data class SpendingTotal(val currency: String, val total: Double)

    fun aggregateSpending(moments: List<MomentDTO>, bills: List<BillDTO>): List<SpendingTotal> {
        val map = HashMap<String, Double>()
        for (bill in bills) {
            val currency = TripText.normalizeCurrency(bill.currency)
            val delta = if (bill.kind == BillKind.REFUND) -bill.amount else bill.amount
            map[currency] = (map[currency] ?: 0.0) + delta
        }
        for (moment in moments) {
            val amount = moment.cost?.amount ?: continue
            if (amount <= 0) continue
            val currency = TripText.normalizeCurrency(moment.cost.currency)
            map[currency] = (map[currency] ?: 0.0) + amount
        }
        return map.map { SpendingTotal(it.key, it.value) }.sortedWith(
            compareByDescending<SpendingTotal> { it.currency == "CNY" && it.total > 0 }
                .thenByDescending { it.total }
                .thenBy { it.currency },
        )
    }
}
