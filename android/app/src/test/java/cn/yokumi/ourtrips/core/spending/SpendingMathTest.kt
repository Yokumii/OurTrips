package cn.yokumi.ourtrips.core.spending

import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.BillKind
import cn.yokumi.ourtrips.core.model.CostInfo
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import org.junit.Assert.assertEquals
import org.junit.Test

/** 花销聚合：账单退款负向、时刻花费并入、CNY 优先排序。 */
class SpendingMathTest {

    private fun bill(amount: Double, currency: String = "CNY", kind: BillKind = BillKind.EXPENSE) = BillDTO(
        id = "b-$amount-$currency-$kind",
        spaceId = "spc",
        tripId = null,
        momentId = null,
        authorId = "usr",
        authorName = "测试",
        authorAvatarColor = "#3b82f6",
        occurredAt = "2026-05-02T10:00:00.000Z",
        dateKey = "2026-05-02",
        kind = kind,
        amount = amount,
        currency = currency,
        category = "",
        note = "",
    )

    private fun moment(amount: Double?, currency: String = "CNY") = MomentDTO(
        id = "m-$amount-$currency",
        spaceId = "spc",
        tripId = null,
        placeId = null,
        authorId = "usr",
        authorName = "测试",
        authorAvatarColor = "#3b82f6",
        kind = MomentKind.MOMENT,
        occurredAt = "2026-05-02T10:00:00.000Z",
        dateKey = "2026-05-02",
        text = "",
        cost = CostInfo(amount = amount, currency = currency),
        media = emptyList(),
        createdAt = "2026-05-02T10:00:00.000Z",
        updatedAt = "2026-05-02T10:00:00.000Z",
    )

    @Test
    fun `expense and moment costs sum by currency`() {
        val totals = SpendingMath.aggregateSpending(
            moments = listOf(moment(50.0), moment(25.5)),
            bills = listOf(bill(100.0)),
        )

        assertEquals(1, totals.size)
        assertEquals(175.5, totals.single { it.currency == "CNY" }.total, 1e-9)
    }

    @Test
    fun `refunds subtract from the total`() {
        val totals = SpendingMath.aggregateSpending(
            moments = emptyList(),
            bills = listOf(bill(100.0), bill(30.0, kind = BillKind.REFUND)),
        )

        assertEquals(70.0, totals.single().total, 1e-9)
    }

    @Test
    fun `rmb alias merges into cny`() {
        val totals = SpendingMath.aggregateSpending(
            moments = emptyList(),
            bills = listOf(bill(10.0), bill(20.0, currency = "RMB")),
        )

        assertEquals(1, totals.size)
        assertEquals(30.0, totals.single().total, 1e-9)
    }

    @Test
    fun `cny sorts first then by amount descending`() {
        val totals = SpendingMath.aggregateSpending(
            moments = listOf(moment(10.0, currency = "JPY")),
            bills = listOf(bill(100.0), bill(200.0, currency = "USD")),
        )

        assertEquals(listOf("CNY", "USD", "JPY"), totals.map { it.currency })
    }

    @Test
    fun `empty inputs produce empty totals`() {
        assertEquals(0, SpendingMath.aggregateSpending(emptyList(), emptyList()).size)
    }
}
