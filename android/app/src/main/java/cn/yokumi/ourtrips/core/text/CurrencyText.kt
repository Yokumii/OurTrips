package cn.yokumi.ourtrips.core.text

import java.util.Locale
import kotlin.math.abs

/** 货币代码归一化与金额格式化（与 Web/iOS 的统一聚合规则一致）。 */
object CurrencyText {

    private val currencySymbols = mapOf(
        "CNY" to "¥",
        "USD" to "$",
        "EUR" to "€",
        "JPY" to "¥",
        "HKD" to "HK$",
        "GBP" to "£",
        "KRW" to "₩",
    )

    /** 归一化币种别名（`RMB`/`¥`/空 → `CNY`）。 */
    fun normalizeCurrency(raw: String?): String {
        val cleaned = raw.orEmpty().trim().uppercase(Locale.ROOT)
        return if (cleaned.isEmpty() || cleaned == "RMB" || cleaned == "¥" || cleaned == "￥") "CNY" else cleaned
    }

    /** `1234.5` → 「¥1,234.5」；整数金额不带小数位。 */
    fun formatCurrency(amount: Double, currency: String = "CNY"): String {
        val normalized = normalizeCurrency(currency)
        val symbol = currencySymbols[normalized] ?: "$normalized "
        val isInt = abs(amount - amount.toLong()) < 0.001
        val formatted = if (isInt) {
            "%,d".format(Locale.ROOT, amount.toLong())
        } else {
            String.format(Locale.ROOT, "%,.1f", amount)
        }
        return symbol + formatted
    }
}
