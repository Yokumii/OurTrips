package cn.yokumi.ourtrips.feature.editor

import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.model.CreateBillRequest

/** 账单编辑器底部抽屉状态。 */
data class BillEditorUiState(
    val defaultTripId: String? = null,
    val defaultDateKey: String? = null,
    val isSaving: Boolean = false,
    val error: AppMessage? = null,
)

/** 账单编辑器的纯动作回调包。 */
data class BillEditorActions(val onSave: (CreateBillRequest) -> Unit = {}, val onDismiss: () -> Unit = {})
