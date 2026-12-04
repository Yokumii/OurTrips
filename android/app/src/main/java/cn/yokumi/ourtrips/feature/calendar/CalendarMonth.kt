package cn.yokumi.ourtrips.feature.calendar

import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** 日历 Tab 的展示模式：月历网格或当月时间流。 */
internal enum class CalendarDisplayMode {
    GRID,
    AGENDA,
}

/** 游标年月值对象，封装安全跨年步进与 `yyyy-MM` 键格式化。 */
internal data class YearMonthCursor(val year: Int, val month: Int) {

    val monthKey: String
        get() = String.format(Locale.ROOT, "%04d-%02d", year, month)

    fun stepMonths(delta: Int): YearMonthCursor {
        val total = year * 12 + (month - 1) + delta
        val nextYear = Math.floorDiv(total, 12)
        val nextMonth = Math.floorMod(total, 12) + 1
        return YearMonthCursor(nextYear, nextMonth)
    }

    companion object {
        fun fromDateKey(dateKey: String): YearMonthCursor? {
            val parts = dateKey.split("-").mapNotNull { it.toIntOrNull() }
            if (parts.size < 2) return null
            val year = parts[0]
            val month = parts[1]
            if (year <= 0 || month !in 1..12) return null
            return YearMonthCursor(year, month)
        }
    }
}

/** 月历 7 列网格中的一个格子：月初/月末留白或具体日期。 */
internal sealed interface CalendarGridSlot {
    val key: String

    data class Blank(override val key: String) : CalendarGridSlot

    data class Day(
        val dateKey: String,
        val dayOfMonth: Int,
        val chinaDay: ChinaCalendarDay?,
        val moments: List<MomentDTO>,
        val bills: List<BillDTO>,
        val thumbMedia: MediaDTO?,
    ) : CalendarGridSlot {
        override val key: String get() = dateKey

        val hasActivity: Boolean
            get() = moments.isNotEmpty() || bills.isNotEmpty()
    }
}

/** 选中单日的聚合展示数据（含所属旅程与前后有记录日期）。 */
internal data class CalendarDayDetail(
    val dateKey: String,
    val moments: List<MomentDTO>,
    val bills: List<BillDTO>,
    val chinaDay: ChinaCalendarDay?,
    val trip: TripDTO?,
    val prevActiveDateKey: String?,
    val nextActiveDateKey: String?,
)

/** 针对单份快照预先建好的日历索引，避免翻月或点选日期时重复分组排序。 */
internal data class CalendarSnapshotData(
    val momentsByDate: Map<String, List<MomentDTO>>,
    val billsByDate: Map<String, List<BillDTO>>,
    val activeMonthKeys: Set<String>,
    val allActiveDateKeys: List<String>,
    val latestActivityCursor: YearMonthCursor?,
)

/** 日历 Tab 纯逻辑：快照索引、周一优先月历网格生成、单日详情与年份列表推导。 */
internal object CalendarModel {

    fun index(snapshot: SpaceSnapshotDTO): CalendarSnapshotData {
        val momentsByDate = snapshot.moments
            .groupBy { it.dateKey }
            .mapValues { (_, list) -> list.sortedBy { it.occurredAt } }
        val billsByDate = snapshot.bills
            .groupBy { it.dateKey }
            .mapValues { (_, list) -> list.sortedBy { it.occurredAt } }

        val activeDates = LinkedHashSet<String>(momentsByDate.size + billsByDate.size).apply {
            addAll(momentsByDate.keys)
            addAll(billsByDate.keys)
        }
        val sortedActiveDates = activeDates.sorted()
        val activeMonths = sortedActiveDates
            .mapNotNull { key -> key.takeIf { it.length >= 7 }?.take(7) }
            .toSet()
        val latestCursor = sortedActiveDates.lastOrNull()?.let(YearMonthCursor::fromDateKey)

        return CalendarSnapshotData(
            momentsByDate = momentsByDate,
            billsByDate = billsByDate,
            activeMonthKeys = activeMonths,
            allActiveDateKeys = sortedActiveDates,
            latestActivityCursor = latestCursor,
        )
    }

    /** 初始游标：优先落在空间最新一条记录/账单所在月份，无数据时回退到今天所在月份。 */
    fun initialCursor(data: CalendarSnapshotData, todayKey: String): YearMonthCursor =
        data.latestActivityCursor ?: YearMonthCursor.fromDateKey(todayKey) ?: YearMonthCursor(2026, 1)

    /** 构建周一优先、7 列补齐的当月网格（按 GMT 计算星期，避免时区边界偏移）。 */
    fun buildMonthSlots(cursor: YearMonthCursor, data: CalendarSnapshotData): List<CalendarGridSlot> {
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("GMT")).apply {
            clear()
            set(cursor.year, cursor.month - 1, 1)
        }
        val daysInMonth = calendar.getActualMaximum(Calendar.DAY_OF_MONTH)
        // Calendar.DAY_OF_WEEK: 1=周日, 2=周一 ... 7=周六 → 转换为 0=周一 ... 6=周日。
        val leadingBlanks = (calendar.get(Calendar.DAY_OF_WEEK) + 5) % 7

        val slots = ArrayList<CalendarGridSlot>(leadingBlanks + daysInMonth + 6)
        repeat(leadingBlanks) { index ->
            slots.add(CalendarGridSlot.Blank("lead-${cursor.monthKey}-$index"))
        }

        for (day in 1..daysInMonth) {
            val dateKey = String.format(Locale.ROOT, "%04d-%02d-%02d", cursor.year, cursor.month, day)
            val moments = data.momentsByDate[dateKey].orEmpty()
            val bills = data.billsByDate[dateKey].orEmpty()
            val thumb = moments.firstNotNullOfOrNull { it.media.firstOrNull() }
            slots.add(
                CalendarGridSlot.Day(
                    dateKey = dateKey,
                    dayOfMonth = day,
                    chinaDay = ChinaCalendar.dayFor(dateKey),
                    moments = moments,
                    bills = bills,
                    thumbMedia = thumb,
                ),
            )
        }

        while (slots.size % 7 != 0) {
            slots.add(CalendarGridSlot.Blank("trail-${cursor.monthKey}-${slots.size}"))
        }
        return slots
    }

    /** 当月有记录或账单的日期列表，按日期倒序排列（最新在前）。 */
    fun activeDaysInMonth(slots: List<CalendarGridSlot>): List<CalendarGridSlot.Day> =
        slots.filterIsInstance<CalendarGridSlot.Day>().filter { it.hasActivity }.asReversed()

    /** 组装单日详情（时刻、账单、节假日、所属旅程、前后有记录日期）。 */
    fun dayDetail(dateKey: String, data: CalendarSnapshotData, trips: List<TripDTO>): CalendarDayDetail =
        CalendarDayDetail(
            dateKey = dateKey,
            moments = data.momentsByDate[dateKey].orEmpty(),
            bills = data.billsByDate[dateKey].orEmpty(),
            chinaDay = ChinaCalendar.dayFor(dateKey),
            trip = trips.firstOrNull { dateKey >= it.startDate && dateKey <= it.endDate },
            prevActiveDateKey = data.allActiveDateKeys.lastOrNull { it < dateKey },
            nextActiveDateKey = data.allActiveDateKeys.firstOrNull { it > dateKey },
        )

    /** 月份选择弹窗中展示的年份清单（从新到旧，涵盖当前游标年、今年、所有活跃年）。 */
    fun pickerYears(
        cursorYear: Int,
        todayYear: Int,
        availableYears: List<Int>,
        data: CalendarSnapshotData,
    ): List<Int> = buildSet {
        add(cursorYear)
        add(todayYear)
        addAll(availableYears)
        data.activeMonthKeys.forEach { monthKey ->
            monthKey.take(4).toIntOrNull()?.let(::add)
        }
    }.sortedDescending()
}
