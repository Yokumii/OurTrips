package cn.yokumi.ourtrips.feature.editor

import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.model.CreateTripRequest
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.model.UpdateTripRequest

/** 旅程编辑器底部抽屉状态。 */
data class TripEditorUiState(
    val editingTrip: TripDTO? = null,
    val isSaving: Boolean = false,
    val error: AppMessage? = null,
) {
    val isEditing: Boolean
        get() = editingTrip != null
}

/** 旅程编辑器的纯动作回调包。 */
data class TripEditorActions(
    val onCreate: (CreateTripRequest) -> Unit = {},
    val onUpdate: (tripId: String, UpdateTripRequest) -> Unit = { _, _ -> },
    val onDelete: (tripId: String) -> Unit = {},
    val onDismiss: () -> Unit = {},
)
