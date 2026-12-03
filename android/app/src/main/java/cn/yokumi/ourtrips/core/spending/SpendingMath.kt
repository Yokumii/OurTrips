package cn.yokumi.ourtrips.core.spending

import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.BillKind
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.text.CurrencyText

/** 旅程花销聚合（含时刻内嵌花费与账单，退款为负向），排序规则与 iOS 一致：CNY 优先、金额降序。 */
object SpendingMath {

    fun aggregateSpending(moments: List<MomentDTO>, bills: List<BillDTO>): List<SpendingTotal> {
        val map = HashMap<String, Double>()
        for (bill in bills) {
            val currency = CurrencyText.normalizeCurrency(bill.currency)
            val delta = if (bill.kind == BillKind.REFUND) -bill.amount else bill.amount
            map[currency] = (map[currency] ?: 0.0) + delta
        }
        for (moment in moments) {
            val amount = moment.cost?.amount ?: continue
            if (amount <= 0) continue
            val currency = CurrencyText.normalizeCurrency(moment.cost.currency)
            map[currency] = (map[currency] ?: 0.0) + amount
        }
        return map.map { SpendingTotal(it.key, it.value) }.sortedWith(
            compareByDescending<SpendingTotal> { it.currency == "CNY" && it.total > 0 }
                .thenByDescending { it.total }
                .thenBy { it.currency },
        )
    }
}
