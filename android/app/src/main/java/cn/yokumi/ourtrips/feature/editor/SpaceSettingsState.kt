package cn.yokumi.ourtrips.feature.editor

import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.model.PatchField
import cn.yokumi.ourtrips.core.model.SpaceInviteDTO

/** 空间设置抽屉的三个标签页（对齐 iOS `SpaceSettingsTab`）。 */
enum class SpaceSettingsTab {
    GENERAL,
    MEMBERS,
    ORGS,
}

/** 空间设置抽屉的展示状态，由 `AppShellViewModel` 驱动。 */
data class SpaceSettingsUiState(
    val selectedTab: SpaceSettingsTab = SpaceSettingsTab.GENERAL,
    val isSavingGeneral: Boolean = false,
    val invites: List<SpaceInviteDTO> = emptyList(),
    val isLoadingInvites: Boolean = false,
    val isCreatingInvite: Boolean = false,
    val isCreatingOrg: Boolean = false,
    val isJoiningOrg: Boolean = false,
    val isSeedingDemo: Boolean = false,
    val feedback: AppMessage? = null,
    val error: AppMessage? = null,
)

/** 空间设置抽屉的纯动作回调包。 */
data class SpaceSettingsActions(
    val onSelectTab: (SpaceSettingsTab) -> Unit = {},
    val onSaveGeneral: (name: String, description: String, mapboxToken: PatchField<String>) -> Unit = { _, _, _ -> },
    val onCreateInvite: (role: String, maxUses: Int?, expiresInDays: Int?) -> Unit = { _, _, _ -> },
    val onRevokeInvite: (inviteId: String) -> Unit = {},
    val onRemoveMember: (userId: String) -> Unit = {},
    val onCreateOrganization: (name: String, description: String) -> Unit = { _, _ -> },
    val onJoinByCode: (code: String) -> Unit = {},
    val onSeedDemo: () -> Unit = {},
    val onShowFeedback: (AppMessage) -> Unit = {},
    val onLogout: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)
