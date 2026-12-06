package cn.yokumi.ourtrips.feature.root

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.yokumi.ourtrips.core.designsystem.EditorialModalBottomSheet
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceMemberDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.model.UserDTO
import cn.yokumi.ourtrips.feature.editor.BillEditorSheetContent
import cn.yokumi.ourtrips.feature.editor.InviteArrivalContent
import cn.yokumi.ourtrips.feature.editor.MomentEditorSheetContent
import cn.yokumi.ourtrips.feature.editor.PhotoLightboxDialog
import cn.yokumi.ourtrips.feature.editor.SpaceSettingsSheetContent
import cn.yokumi.ourtrips.feature.editor.TripEditorSheetContent

/**
 * 全局模态的渲染层，对应 iOS 的 appGlobalModals modifier：
 * 由 [ShellModalBindings] 驱动；挂在主外壳上，离开主界面（登出/会话失效）时随组合销毁，不会残留。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModalHost(
    bindings: ShellModalBindings,
    modifier: Modifier = Modifier,
    currentSpace: SpaceDTO? = null,
    currentMembers: List<SpaceMemberDTO> = emptyList(),
    currentUser: UserDTO? = null,
    currentTrips: List<TripDTO> = emptyList(),
    currentPlaces: List<PlaceDTO> = emptyList(),
    availableYears: List<Int> = emptyList(),
) {
    val momentDraft by bindings.momentDraftFlow.collectAsStateWithLifecycle()

    if (bindings.invite != null) {
        EditorialModalBottomSheet(
            onDismissRequest = bindings.onDismissInvite,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            modifier = modifier,
        ) {
            InviteArrivalContent(
                invite = bindings.invite,
                previewState = bindings.invitePreview,
                existingSpace = bindings.existingSpace,
                onClose = bindings.onDismissInvite,
                onAccept = bindings.onAcceptInvite,
                onEnterExisting = bindings.onEnterExistingSpace,
            )
        }
    }

    if (bindings.spaceSettings != null) {
        EditorialModalBottomSheet(
            onDismissRequest = bindings.spaceSettingsActions.onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            SpaceSettingsSheetContent(
                state = bindings.spaceSettings,
                currentSpace = currentSpace,
                members = currentMembers,
                currentUser = currentUser,
                actions = bindings.spaceSettingsActions,
            )
        }
    }

    if (bindings.billEditor != null) {
        EditorialModalBottomSheet(
            onDismissRequest = { if (!bindings.billEditor.isSaving) bindings.billEditorActions.onDismiss() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            BillEditorSheetContent(
                state = bindings.billEditor,
                trips = currentTrips,
                actions = bindings.billEditorActions,
            )
        }
    }

    val activeDraft = momentDraft
    if (activeDraft != null && !activeDraft.isSuspendedForMapPick) {
        EditorialModalBottomSheet(
            onDismissRequest = { if (!activeDraft.isSaving) bindings.momentEditorActions.onDismiss() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            MomentEditorSheetContent(
                state = activeDraft,
                places = currentPlaces,
                trips = currentTrips,
                actions = bindings.momentEditorActions,
            )
        }
    }

    if (bindings.tripEditor != null) {
        val editingTrip = bindings.tripEditor.editingTrip
        val canDeleteTrip = editingTrip != null && (
            currentSpace?.isAdmin == true ||
                (currentUser != null && editingTrip.createdBy == currentUser.id)
            )
        EditorialModalBottomSheet(
            onDismissRequest = { if (!bindings.tripEditor.isSaving) bindings.tripEditorActions.onDismiss() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            TripEditorSheetContent(
                state = bindings.tripEditor,
                places = currentPlaces,
                availableYears = availableYears,
                canDelete = canDeleteTrip,
                actions = bindings.tripEditorActions,
            )
        }
    }

    if (bindings.lightbox != null && bindings.lightbox.media.isNotEmpty()) {
        PhotoLightboxDialog(
            media = bindings.lightbox.media,
            initialIndex = bindings.lightbox.initialIndex,
            onDismiss = bindings.onDismissLightbox,
        )
    }
}
