package cn.yokumi.ourtrips.core.text

import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

/** 旅程日期与时间文案：通过显式注入 Locale 验证中英文分支，不依赖全局默认 Locale。 */
class DateTextTest {

    @Test
    fun `date formats use the chinese branch`() {
        val zh = Locale.CHINA
        assertEquals("5 月 2 日", DateText.formatDate("2026-05-02", locale = zh))
        assertEquals("2026 年 5 月 2 日", DateText.formatDate("2026-05-02", includeYear = true, locale = zh))
        assertEquals("2026 年 5 月 2 日", DateText.formatDateRange("2026-05-02", "2026-05-02", locale = zh))
        assertEquals("2026 年 5 月 2–4 日", DateText.formatDateRange("2026-05-02", "2026-05-04", locale = zh))
        assertEquals("2026 年 5 月 2 日 – 6 月 4 日", DateText.formatDateRange("2026-05-02", "2026-06-04", locale = zh))
        assertEquals("2025.12.30 – 2026.1.2", DateText.formatDateRange("2025-12-30", "2026-01-02", locale = zh))
    }

    @Test
    fun `date formats use the english branch`() {
        val en = Locale.US
        assertEquals("May 2", DateText.formatDate("2026-05-02", locale = en))
        assertEquals("May 2, 2026", DateText.formatDate("2026-05-02", includeYear = true, locale = en))
        assertEquals("May 2, 2026", DateText.formatDateRange("2026-05-02", "2026-05-02", locale = en))
        assertEquals("May 2 – Jun 4, 2026", DateText.formatDateRange("2026-05-02", "2026-06-04", locale = en))
        assertEquals("Dec 30, 2025 – Jan 2, 2026", DateText.formatDateRange("2025-12-30", "2026-01-02", locale = en))
    }

    @Test
    fun `unparseable date keys fall back to the raw input`() {
        assertEquals("未知", DateText.formatDate("未知", locale = Locale.CHINA))
        assertEquals("未知", DateText.formatDateRange("未知", "2026-01-02", locale = Locale.CHINA))
    }

    @Test
    fun `weekday resolves through gmt calendar`() {
        // 2026-05-02 是周六。
        assertEquals("周六", DateText.weekday("2026-05-02", locale = Locale.CHINA))
        assertEquals("周日", DateText.weekday("2026-05-03", locale = Locale.CHINA))
        assertEquals("Sat", DateText.weekday("2026-05-02", locale = Locale.US))
        assertEquals("", DateText.weekday("bad", locale = Locale.CHINA))
    }

    @Test
    fun `time hm extracts hh mm from iso timestamps`() {
        assertEquals("09:05", DateText.formatTimeHm("2026-05-02T09:05:00.000Z"))
        assertEquals("", DateText.formatTimeHm("2026-05-02"))
        assertEquals("", DateText.formatTimeHm("2026-05-02T9"))
    }

    @Test
    fun `calendar headers and month labels follow injected locale`() {
        assertEquals(listOf("一", "二", "三", "四", "五", "六", "日"), DateText.weekdayColumnHeaders(Locale.CHINA))
        assertEquals(listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"), DateText.weekdayColumnHeaders(Locale.US))
        assertEquals("2026 年 5 月", DateText.formatMonthYear(2026, 5, Locale.CHINA))
        assertEquals("May 2026", DateText.formatMonthYear(2026, 5, Locale.US))
        assertEquals("5 月", DateText.formatMonthLabel(5, Locale.CHINA))
        assertEquals("May", DateText.formatMonthLabel(5, Locale.US))
    }

    @Test
    fun `todayKey formats using injected timezone and instant`() {
        // 2026-05-01T20:00:00Z = UTC+8 的 2026-05-02 04:00:00
        val instant = 1777665600000L
        assertEquals("2026-05-01", DateText.todayKey(TimeZone.getTimeZone("UTC"), instant))
        assertEquals("2026-05-02", DateText.todayKey(TimeZone.getTimeZone("GMT+8"), instant))
    }
}
