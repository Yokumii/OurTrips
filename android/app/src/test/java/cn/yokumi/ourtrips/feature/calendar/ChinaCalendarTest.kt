package cn.yokumi.ourtrips.feature.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 中国法定节假日与调休查询表纯逻辑测试。 */
class ChinaCalendarTest {

    @Test
    fun `resolves day off and adjusted workday across years`() {
        assertEquals(
            ChinaCalendarDay(ChinaCalendarDayKind.DAY_OFF, listOf(ChinaHoliday.NEW_YEAR)),
            ChinaCalendar.dayFor("2022-12-31"),
        )
        assertEquals(
            ChinaCalendarDay(ChinaCalendarDayKind.DAY_OFF, listOf(ChinaHoliday.LABOR_DAY)),
            ChinaCalendar.dayFor("2026-05-01"),
        )
        assertEquals(
            ChinaCalendarDay(ChinaCalendarDayKind.WORKDAY, listOf(ChinaHoliday.LABOR_DAY)),
            ChinaCalendar.dayFor("2026-05-09"),
        )
        assertEquals(
            ChinaCalendarDay(ChinaCalendarDayKind.DAY_OFF, listOf(ChinaHoliday.SPRING_FESTIVAL)),
            ChinaCalendar.dayFor("2026-02-23"),
        )
        assertEquals(
            ChinaCalendarDay(ChinaCalendarDayKind.WORKDAY, listOf(ChinaHoliday.SPRING_FESTIVAL)),
            ChinaCalendar.dayFor("2026-02-28"),
        )
    }

    @Test
    fun `preserves combined holiday ordering for 2023 and 2025`() {
        assertEquals(
            ChinaCalendarDay(
                ChinaCalendarDayKind.DAY_OFF,
                listOf(ChinaHoliday.MID_AUTUMN, ChinaHoliday.NATIONAL_DAY),
            ),
            ChinaCalendar.dayFor("2023-10-01"),
        )
        assertEquals(
            ChinaCalendarDay(
                ChinaCalendarDayKind.DAY_OFF,
                listOf(ChinaHoliday.NATIONAL_DAY, ChinaHoliday.MID_AUTUMN),
            ),
            ChinaCalendar.dayFor("2025-10-06"),
        )
        assertEquals(
            ChinaCalendarDay(
                ChinaCalendarDayKind.WORKDAY,
                listOf(ChinaHoliday.NATIONAL_DAY, ChinaHoliday.MID_AUTUMN),
            ),
            ChinaCalendar.dayFor("2025-10-11"),
        )
    }

    @Test
    fun `returns null for regular days and unsupported years`() {
        assertNull(ChinaCalendar.dayFor("2026-05-12"))
        assertNull(ChinaCalendar.dayFor("2020-01-01"))
        assertNull(ChinaCalendar.dayFor("invalid"))
    }
}
