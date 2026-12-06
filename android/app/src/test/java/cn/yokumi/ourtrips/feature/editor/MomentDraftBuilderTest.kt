package cn.yokumi.ourtrips.feature.editor

import cn.yokumi.ourtrips.core.model.CostInfo
import cn.yokumi.ourtrips.core.model.CostKind
import cn.yokumi.ourtrips.core.model.CostVerdict
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MomentDraftBuilderTest {

    @Test
    fun fromContextPreservesExistingMomentFieldsAndOriginalIso() {
        val existing = MomentDTO(
            id = "m1",
            spaceId = "s1",
            tripId = "t1",
            placeId = "p1",
            authorId = "u1",
            authorName = "阿明",
            authorAvatarColor = "#2563EB",
            kind = MomentKind.CHECKIN,
            occurredAt = "2026-05-02T18:45:00+09:00",
            dateKey = "2026-05-02",
            text = "京都拉面",
            cost = CostInfo(
                kind = CostKind.FOOD,
                items = listOf("豚骨拉面", "煎饺"),
                verdict = CostVerdict.GOOD,
                amount = 1800.0,
                currency = "JPY",
                people = 2,
            ),
            media = emptyList(),
            createdAt = "2026-05-02T18:45:00+09:00",
            updatedAt = "2026-05-02T18:45:00+09:00",
        )

        val draft = MomentDraftBuilder.fromContext(editingMoment = existing)

        assertTrue(draft.isEditing)
        assertEquals("2026-05-02", draft.dateKey)
        assertEquals(18, draft.hour)
        assertEquals(45, draft.minute)
        assertEquals("2026-05-02T18:45:00+09:00", MomentDraftBuilder.resolveOccurredAtIso(draft))
        assertEquals("JPY", draft.costCurrency)
        assertEquals("1800", draft.costAmount)
        assertEquals("豚骨拉面、煎饺", draft.costItems)
        assertEquals("2", draft.costPeople)
    }

    @Test
    fun buildCostInfoSplitsItemsAndHandlesDisabledCost() {
        val disabled = MomentDraftUiState(hasCost = false)
        assertNull(MomentDraftBuilder.buildCostInfo(disabled))

        val enabled = MomentDraftUiState(
            hasCost = true,
            costKind = CostKind.FOOD,
            costVerdict = CostVerdict.GOOD,
            costItems = "西湖醋鱼、东坡肉, 龙井虾仁，叫花鸡",
            costAmount = "268.5",
            costCurrency = "cny",
            costPeople = "3",
        )
        val cost = MomentDraftBuilder.buildCostInfo(enabled)
        assertEquals(listOf("西湖醋鱼", "东坡肉", "龙井虾仁", "叫花鸡"), cost?.items)
        assertEquals("CNY", cost?.currency)
        assertEquals(268.5, cost?.amount ?: 0.0, 0.001)
        assertEquals(3, cost?.people)
    }
}
