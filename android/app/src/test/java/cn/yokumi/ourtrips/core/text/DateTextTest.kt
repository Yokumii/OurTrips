package cn.yokumi.ourtrips.core.text

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/** 旅程日期与时间文案（强制中文 Locale，与 iOS 中文分支逐字对齐）。 */
class DateTextTest {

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
        assertEquals("5 月 2 日", DateText.formatDate("2026-05-02"))
        assertEquals("2026 年 5 月 2 日", DateText.formatDate("2026-05-02", includeYear = true))
        assertEquals("2026 年 5 月 2 日", DateText.formatDateRange("2026-05-02", "2026-05-02"))
        assertEquals("2026 年 5 月 2–4 日", DateText.formatDateRange("2026-05-02", "2026-05-04"))
        assertEquals("2026 年 5 月 2 日 – 6 月 4 日", DateText.formatDateRange("2026-05-02", "2026-06-04"))
        assertEquals("2025.12.30 – 2026.1.2", DateText.formatDateRange("2025-12-30", "2026-01-02"))
    }

    @Test
    fun `unparseable date keys fall back to the raw input`() = withChineseLocale {
        assertEquals("未知", DateText.formatDate("未知"))
        assertEquals("未知", DateText.formatDateRange("未知", "2026-01-02"))
    }

    @Test
    fun `weekday resolves through gmt calendar`() = withChineseLocale {
        // 2026-05-02 是周六。
        assertEquals("周六", DateText.weekday("2026-05-02"))
        assertEquals("周日", DateText.weekday("2026-05-03"))
        assertEquals("", DateText.weekday("bad"))
    }

    @Test
    fun `time hm extracts hh mm from iso timestamps`() {
        assertEquals("09:05", DateText.formatTimeHm("2026-05-02T09:05:00.000Z"))
        assertEquals("", DateText.formatTimeHm("2026-05-02"))
        assertEquals("", DateText.formatTimeHm("2026-05-02T9"))
    }
}
