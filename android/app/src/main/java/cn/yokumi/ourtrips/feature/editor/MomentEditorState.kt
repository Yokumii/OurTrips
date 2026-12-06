package cn.yokumi.ourtrips.feature.editor

import android.net.Uri
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.model.CostInfo
import cn.yokumi.ourtrips.core.model.CostKind
import cn.yokumi.ourtrips.core.model.CostVerdict
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.text.CurrencyText
import cn.yokumi.ourtrips.core.text.DateText
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 记一笔（新建 / 编辑时刻）草稿状态，由 `AppShellViewModel` 托管：
 * 切去地图选点时仅置 [isSuspendedForMapPick] 为 true，保留全部表单与已上传媒体不丢失。
 */
data class MomentDraftUiState(
    val draftId: Long = 0L,
    val editingMoment: MomentDTO? = null,
    val isSuspendedForMapPick: Boolean = false,
    val text: String = "",
    val kind: MomentKind = MomentKind.MOMENT,
    val dateKey: String = DateText.todayKey(),
    val hour: Int = 12,
    val minute: Int = 0,
    val originalOccurredAtIso: String? = null,
    val occurredAtModified: Boolean = false,
    val tripId: String = "",
    val placeId: String = "",
    val creatingPlace: Boolean = false,
    val newPlaceName: String = "",
    val newPlaceKind: String = "spot",
    val newPlaceLat: String = "",
    val newPlaceLng: String = "",
    val newPlaceNote: String = "",
    val hasCost: Boolean = false,
    val costKind: CostKind = CostKind.FOOD,
    val costVerdict: CostVerdict? = null,
    val costItems: String = "",
    val costAmount: String = "",
    val costCurrency: String = "CNY",
    val costPeople: String = "",
    val uploadedMedia: List<MediaDTO> = emptyList(),
    val newlyUploadedIds: Set<String> = emptySet(),
    val mediaModified: Boolean = false,
    val isUploading: Boolean = false,
    val exifHint: AppMessage? = null,
    val isSaving: Boolean = false,
    val error: AppMessage? = null,
) {
    val isEditing: Boolean
        get() = editingMoment != null
}

/** 记一笔编辑器的纯动作回调包。 */
data class MomentEditorActions(
    val onUpdate: ((MomentDraftUiState) -> MomentDraftUiState) -> Unit = {},
    val onPickPhotos: (List<Uri>) -> Unit = {},
    val onRemoveMedia: (MediaDTO) -> Unit = {},
    val onStartMapPick: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)

/** 记一笔草稿的纯逻辑构建器（无 Android/Compose 依赖，便于本地 JVM 单测）。 */
internal object MomentDraftBuilder {
    private val nextDraftId = AtomicLong(1L)

    fun fromContext(
        editingMoment: MomentDTO? = null,
        defaultTripId: String? = null,
        defaultPlaceId: String? = null,
        defaultDateKey: String? = null,
        todayKey: String = DateText.todayKey(),
        currentHourMinute: Pair<Int, Int> = DateText.currentLocalHourMinute(),
    ): MomentDraftUiState {
        val draftId = nextDraftId.getAndIncrement()
        if (editingMoment != null) {
            val parsedTime = parseOccurredAtDateTime(editingMoment.occurredAt)
            val cost = editingMoment.cost
            return MomentDraftUiState(
                draftId = draftId,
                editingMoment = editingMoment,
                text = editingMoment.text,
                kind = editingMoment.kind,
                dateKey = parsedTime?.first ?: editingMoment.dateKey,
                hour = parsedTime?.second ?: currentHourMinute.first,
                minute = parsedTime?.third ?: currentHourMinute.second,
                originalOccurredAtIso = editingMoment.occurredAt,
                occurredAtModified = false,
                tripId = editingMoment.tripId.orEmpty(),
                placeId = editingMoment.placeId.orEmpty(),
                hasCost = cost != null,
                costKind = cost?.kind ?: CostKind.FOOD,
                costVerdict = cost?.verdict,
                costItems = cost?.items?.joinToString("、").orEmpty(),
                costAmount = cost?.amount?.let(::formatEditableAmount).orEmpty(),
                costCurrency = cost?.currency?.let(CurrencyText::normalizeCurrency) ?: "CNY",
                costPeople = cost?.people?.toString().orEmpty(),
                uploadedMedia = editingMoment.media,
            )
        }
        return MomentDraftUiState(
            draftId = draftId,
            dateKey = defaultDateKey ?: todayKey,
            hour = currentHourMinute.first,
            minute = currentHourMinute.second,
            tripId = defaultTripId.orEmpty(),
            placeId = defaultPlaceId.orEmpty(),
        )
    }

    /** 从 ISO 时间戳提取 `(dateKey, hour, minute)`，保留原始本地墙钟时间。 */
    fun parseOccurredAtDateTime(iso: String): Triple<String, Int, Int>? {
        val tIndex = iso.indexOf('T')
        if (tIndex < 10) return null
        val datePart = iso.substring(0, 10)
        val afterT = iso.substring(tIndex + 1)
        if (afterT.length < 5) return null
        val hour = afterT.substring(0, 2).toIntOrNull() ?: return null
        val minute = afterT.substring(3, 5).toIntOrNull() ?: return null
        return Triple(datePart, hour.coerceIn(0, 23), minute.coerceIn(0, 59))
    }

    /** 将草稿中的花销与评价表单组装为 `CostInfo`；未开启花销时返回 null。 */
    fun buildCostInfo(draft: MomentDraftUiState): CostInfo? {
        if (!draft.hasCost) return null
        val items = draft.costItems
            .split(Regex("[、,，\n]"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val amount = draft.costAmount.trim().toDoubleOrNull()?.takeIf { it >= 0.0 }
        val people = draft.costPeople.trim().toIntOrNull()?.takeIf { it > 0 }
        return CostInfo(
            kind = draft.costKind,
            items = items,
            verdict = draft.costVerdict,
            amount = amount,
            currency = CurrencyText.normalizeCurrency(draft.costCurrency),
            people = people,
        )
    }

    fun resolveOccurredAtIso(draft: MomentDraftUiState): String {
        if (!draft.occurredAtModified && !draft.originalOccurredAtIso.isNullOrEmpty()) {
            return draft.originalOccurredAtIso
        }
        return DateText.formatIsoWithLocalOffset(
            dateKey = draft.dateKey,
            hour = draft.hour,
            minute = draft.minute,
        )
    }

    private fun formatEditableAmount(value: Double): String = if (abs(value.roundToInt() - value) < 0.0001) {
        value.roundToInt().toString()
    } else {
        value.toString()
    }
}
