package cn.yokumi.ourtrips.feature.root

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import cn.yokumi.ourtrips.core.deeplink.PendingInviteLink
import cn.yokumi.ourtrips.core.designsystem.EditorialModalBottomSheet
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceMemberDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.model.UserDTO
import cn.yokumi.ourtrips.feature.editor.BillEditorActions
import cn.yokumi.ourtrips.feature.editor.BillEditorSheetContent
import cn.yokumi.ourtrips.feature.editor.BillEditorUiState
import cn.yokumi.ourtrips.feature.editor.InviteArrivalContent
import cn.yokumi.ourtrips.feature.editor.MomentDraftUiState
import cn.yokumi.ourtrips.feature.editor.MomentEditorActions
import cn.yokumi.ourtrips.feature.editor.MomentEditorSheetContent
import cn.yokumi.ourtrips.feature.editor.PhotoLightboxDialog
import cn.yokumi.ourtrips.feature.editor.SpaceSettingsActions
import cn.yokumi.ourtrips.feature.editor.SpaceSettingsSheetContent
import cn.yokumi.ourtrips.feature.editor.SpaceSettingsUiState
import cn.yokumi.ourtrips.feature.editor.TripEditorActions
import cn.yokumi.ourtrips.feature.editor.TripEditorSheetContent
import cn.yokumi.ourtrips.feature.editor.TripEditorUiState

/**
 * 全局模态的渲染层，对应 iOS 的 appGlobalModals modifier：
 * 由 [ShellUiState] 驱动；挂在主外壳上，离开主界面（登出/会话失效）时随组合销毁，不会残留。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModalHost(
    invite: PendingInviteLink?,
    invitePreview: InvitePreviewUiState,
    existingSpace: SpaceDTO?,
    onDismissInvite: () -> Unit,
    onAcceptInvite: () -> Unit,
    onEnterExistingSpace: (SpaceDTO) -> Unit,
    modifier: Modifier = Modifier,
    lightbox: LightboxUiState? = null,
    onDismissLightbox: () -> Unit = {},
    spaceSettings: SpaceSettingsUiState? = null,
    currentSpace: SpaceDTO? = null,
    currentMembers: List<SpaceMemberDTO> = emptyList(),
    currentUser: UserDTO? = null,
    spaceSettingsActions: SpaceSettingsActions = SpaceSettingsActions(),
    billEditor: BillEditorUiState? = null,
    currentTrips: List<TripDTO> = emptyList(),
    billEditorActions: BillEditorActions = BillEditorActions(),
    momentDraft: MomentDraftUiState? = null,
    currentPlaces: List<PlaceDTO> = emptyList(),
    momentEditorActions: MomentEditorActions = MomentEditorActions(),
    tripEditor: TripEditorUiState? = null,
    availableYears: List<Int> = emptyList(),
    tripEditorActions: TripEditorActions = TripEditorActions(),
) {
    if (invite != null) {
        EditorialModalBottomSheet(
            onDismissRequest = onDismissInvite,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            modifier = modifier,
        ) {
            InviteArrivalContent(
                invite = invite,
                previewState = invitePreview,
                existingSpace = existingSpace,
                onClose = onDismissInvite,
                onAccept = onAcceptInvite,
                onEnterExisting = onEnterExistingSpace,
            )
        }
    }

    if (spaceSettings != null) {
        EditorialModalBottomSheet(
            onDismissRequest = spaceSettingsActions.onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            SpaceSettingsSheetContent(
                state = spaceSettings,
                currentSpace = currentSpace,
                members = currentMembers,
                currentUser = currentUser,
                actions = spaceSettingsActions,
            )
        }
    }

    if (billEditor != null) {
        EditorialModalBottomSheet(
            onDismissRequest = { if (!billEditor.isSaving) billEditorActions.onDismiss() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            BillEditorSheetContent(
                state = billEditor,
                trips = currentTrips,
                actions = billEditorActions,
            )
        }
    }

    if (momentDraft != null && !momentDraft.isSuspendedForMapPick) {
        EditorialModalBottomSheet(
            onDismissRequest = { if (!momentDraft.isSaving) momentEditorActions.onDismiss() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            MomentEditorSheetContent(
                state = momentDraft,
                places = currentPlaces,
                trips = currentTrips,
                actions = momentEditorActions,
            )
        }
    }

    if (tripEditor != null) {
        val editingTrip = tripEditor.editingTrip
        val canDeleteTrip = editingTrip != null && (
            currentSpace?.isAdmin == true ||
                (currentUser != null && editingTrip.createdBy == currentUser.id)
            )
        EditorialModalBottomSheet(
            onDismissRequest = { if (!tripEditor.isSaving) tripEditorActions.onDismiss() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            TripEditorSheetContent(
                state = tripEditor,
                places = currentPlaces,
                availableYears = availableYears,
                canDelete = canDeleteTrip,
                actions = tripEditorActions,
            )
        }
    }

    if (lightbox != null && lightbox.media.isNotEmpty()) {
        PhotoLightboxDialog(
            media = lightbox.media,
            initialIndex = lightbox.initialIndex,
            onDismiss = onDismissLightbox,
        )
    }
}
