package cn.yokumi.ourtrips.core.spending

/** 按币种汇总后的净花销。 */
data class SpendingTotal(
    val currency: String,
    val total: Double,
)
