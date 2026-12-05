package cn.yokumi.ourtrips.feature.review

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 365 天日历墙 Canvas 点击命中与近邻吸附单元测试。 */
class ReviewYearMosaicTest {

    private fun febDays(activeDays: Set<Int>): List<ReviewMosaicDay> = (1..28).map { day ->
        val dateKey = "2025-02-%02d".format(day)
        val hasRecords = day in activeDays
        ReviewMosaicDay(
            dateKey = dateKey,
            dayOfMonth = day,
            hasRecords = hasRecords,
            hasPhoto = hasRecords,
            hasWords = false,
            inTrip = false,
            prevInTrip = false,
            nextInTrip = false,
        )
    }

    @Test
    fun `direct tap on active day resolves exact date key`() {
        val days = febDays(activeDays = setOf(5, 10))
        val widthPx = 310f // 10px per slot
        assertEquals("2025-02-05", resolveMosaicTapDateKey(days, xPx = 45f, widthPx = widthPx, snapRadiusPx = 18f))
        assertEquals("2025-02-10", resolveMosaicTapDateKey(days, xPx = 95f, widthPx = widthPx, snapRadiusPx = 18f))
    }

    @Test
    fun `tap on adjacent empty slot snaps to nearest active day within radius`() {
        val days = febDays(activeDays = setOf(5, 10))
        val widthPx = 310f // 10px per slot; day 5 center = 45f, day 10 center = 95f
        // 点击第 6 天左侧（x = 55f，距第 5 天中心 10px <= 18px）应吸附到 2025-02-05。
        assertEquals("2025-02-05", resolveMosaicTapDateKey(days, xPx = 55f, widthPx = widthPx, snapRadiusPx = 18f))
        // 点击第 8 天（x = 75f，距第 5 天 30px、距第 10 天 20px，均超 18px）不命中。
        assertNull(resolveMosaicTapDateKey(days, xPx = 75f, widthPx = widthPx, snapRadiusPx = 18f))
    }

    @Test
    fun `tap on trailing padding slots of short month snaps safely without out of bounds`() {
        val days = febDays(activeDays = setOf(28))
        val widthPx = 310f // day 28 center = 275f
        // 点击 2 月末尾空白槽位（第 29 天位置 x = 285f，距第 28 天 10px <= 18px）。
        assertEquals("2025-02-28", resolveMosaicTapDateKey(days, xPx = 285f, widthPx = widthPx, snapRadiusPx = 18f))
        // 距第 28 天超出半径时返回 null。
        assertNull(resolveMosaicTapDateKey(days, xPx = 305f, widthPx = widthPx, snapRadiusPx = 18f))
    }

    @Test
    fun `empty month or non-positive width returns null`() {
        val days = febDays(activeDays = emptySet())
        assertNull(resolveMosaicTapDateKey(days, xPx = 50f, widthPx = 310f, snapRadiusPx = 18f))
        assertNull(resolveMosaicTapDateKey(emptyList(), xPx = 50f, widthPx = 310f, snapRadiusPx = 18f))
        assertNull(resolveMosaicTapDateKey(febDays(setOf(1)), xPx = 5f, widthPx = 0f, snapRadiusPx = 18f))
    }
}
