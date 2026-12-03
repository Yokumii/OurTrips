package cn.yokumi.ourtrips.feature.trips

import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.spending.SpendingMath
import cn.yokumi.ourtrips.core.spending.SpendingTotal

/** 旅程时间线单条记录：时刻气泡或账单气泡。 */
internal sealed interface TimelineItem {
    val dateKey: String
    val occurredAt: String

    data class Moment(val moment: MomentDTO) : TimelineItem {
        override val dateKey: String get() = moment.dateKey
        override val occurredAt: String get() = moment.occurredAt
    }

    data class Bill(val bill: BillDTO) : TimelineItem {
        override val dateKey: String get() = bill.dateKey
        override val occurredAt: String get() = bill.occurredAt
    }
}

/** 旅程时间线按日分组。 */
internal data class TimelineDay(
    val dateKey: String,
    val items: List<TimelineItem>,
)

/** 旅程详情页的派生展示数据（由稳定快照输入一次性计算并记忆）。 */
internal data class TripDetailTimeline(
    val moments: List<MomentDTO>,
    val bills: List<BillDTO>,
    val collage: List<MediaDTO>,
    val spending: List<SpendingTotal>,
    val days: List<TimelineDay>,
)

/** 旅程详情页的纯逻辑派生：账单归属、按日合并与花销汇总。 */
internal object TripTimeline {

    private const val COLLAGE_LIMIT = 6

    /** 归属于 [trip] 的账单：显式绑定该旅程，或未绑定任何旅程且日期落在旅程起止区间内。 */
    fun billsForTrip(trip: TripDTO, allBills: List<BillDTO>): List<BillDTO> =
        allBills
            .filter { bill ->
                bill.tripId == trip.id ||
                    (bill.tripId == null && bill.dateKey >= trip.startDate && bill.dateKey <= trip.endDate)
            }
            .sortedBy { it.occurredAt }

    /** 按 `dateKey` 合并时刻与账单，日内按 `occurredAt` 稳定排序（同时间戳时刻在前），日期升序。 */
    fun groupDays(moments: List<MomentDTO>, bills: List<BillDTO>): List<TimelineDay> {
        val byDay = LinkedHashMap<String, MutableList<TimelineItem>>()
        for (moment in moments) {
            byDay.getOrPut(moment.dateKey) { mutableListOf() }.add(TimelineItem.Moment(moment))
        }
        for (bill in bills) {
            byDay.getOrPut(bill.dateKey) { mutableListOf() }.add(TimelineItem.Bill(bill))
        }
        return byDay
            .map { (dateKey, items) -> TimelineDay(dateKey, items.sortedBy { it.occurredAt }) }
            .sortedBy { it.dateKey }
    }

    /** 基于快照索引与全部账单构建旅程详情所需的全部派生集合。 */
    fun build(
        trip: TripDTO,
        momentsById: Map<String, MomentDTO>,
        allBills: List<BillDTO>,
    ): TripDetailTimeline {
        val moments = trip.momentIds.mapNotNull { momentsById[it] }.sortedBy { it.occurredAt }
        val bills = billsForTrip(trip, allBills)
        val collage = moments.flatMap { it.media }.take(COLLAGE_LIMIT)
        val spending = SpendingMath.aggregateSpending(moments, bills)
        val days = groupDays(moments, bills)
        return TripDetailTimeline(
            moments = moments,
            bills = bills,
            collage = collage,
            spending = spending,
            days = days,
        )
    }
}
