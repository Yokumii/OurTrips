package cn.yokumi.ourtrips.core.geo

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/** 旅程日期/货币文案（强制中文 Locale，与 iOS 中文分支逐字对齐）。 */
class TripTextTest {

    private val zhLocale = Locale.CHINA
    private val original: Locale = Locale.getDefault()

    private fun withChineseLocale(block: () -> Unit) {
        Locale.setDefault(zhLocale)
        try {
            block()
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun `date formats use the chinese branch`() = withChineseLocale {
        assertEquals("5 月 2 日", TripText.formatDate("2026-05-02"))
        assertEquals("2026 年 5 月 2 日", TripText.formatDate("2026-05-02", includeYear = true))
        assertEquals("2026 年 5 月 2 日", TripText.formatDateRange("2026-05-02", "2026-05-02"))
        assertEquals("2026 年 5 月 2–4 日", TripText.formatDateRange("2026-05-02", "2026-05-04"))
        assertEquals("2026 年 5 月 2 日 – 6 月 4 日", TripText.formatDateRange("2026-05-02", "2026-06-04"))
        assertEquals("2025.12.30 – 2026.1.2", TripText.formatDateRange("2025-12-30", "2026-01-02"))
    }

    @Test
    fun `unparseable date keys fall back to the raw input`() = withChineseLocale {
        assertEquals("未知", TripText.formatDate("未知"))
        assertEquals("未知", TripText.formatDateRange("未知", "2026-01-02"))
    }

    @Test
    fun `weekday resolves through gmt calendar`() = withChineseLocale {
        // 2026-05-02 是周六。
        assertEquals("周六", TripText.weekday("2026-05-02"))
        assertEquals("周日", TripText.weekday("2026-05-03"))
        assertEquals("", TripText.weekday("bad"))
    }

    @Test
    fun `time hm extracts hh mm from iso timestamps`() {
        assertEquals("09:05", TripText.formatTimeHm("2026-05-02T09:05:00.000Z"))
        assertEquals("", TripText.formatTimeHm("2026-05-02"))
        assertEquals("", TripText.formatTimeHm("2026-05-02T9"))
    }

    @Test
    fun `currency normalization maps aliases to cny`() {
        assertEquals("CNY", TripText.normalizeCurrency("RMB"))
        assertEquals("CNY", TripText.normalizeCurrency("¥"))
        assertEquals("CNY", TripText.normalizeCurrency("  "))
        assertEquals("USD", TripText.normalizeCurrency("usd"))
    }

    @Test
    fun `currency formatting keeps integers compact`() = withChineseLocale {
        assertEquals("¥1,234", TripText.formatCurrency(1234.0))
        assertEquals("¥1,234.5", TripText.formatCurrency(1234.5))
        assertEquals("$99", TripText.formatCurrency(99.0, "USD"))
        assertEquals("£12", TripText.formatCurrency(12.0, "GBP"))
        // 未收录的币种回退为「ISO 代码 + 空格」。
        assertEquals("CHF 12", TripText.formatCurrency(12.0, "CHF"))
    }
}
