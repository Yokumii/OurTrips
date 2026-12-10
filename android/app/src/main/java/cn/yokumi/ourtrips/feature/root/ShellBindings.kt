package cn.yokumi.ourtrips.feature.root

import cn.yokumi.ourtrips.core.deeplink.PendingInviteLink
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.PlaybackMapOverlay
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.feature.editor.BillEditorActions
import cn.yokumi.ourtrips.feature.editor.BillEditorUiState
import cn.yokumi.ourtrips.feature.editor.MomentDraftUiState
import cn.yokumi.ourtrips.feature.editor.MomentEditorActions
import cn.yokumi.ourtrips.feature.editor.SpaceSettingsActions
import cn.yokumi.ourtrips.feature.editor.SpaceSettingsTab
import cn.yokumi.ourtrips.feature.editor.SpaceSettingsUiState
import cn.yokumi.ourtrips.feature.editor.TripEditorActions
import cn.yokumi.ourtrips.feature.editor.TripEditorUiState
import cn.yokumi.ourtrips.feature.playback.PlaybackUiActions
import cn.yokumi.ourtrips.feature.playback.TripPlaybackUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 全局模态层绑定包（供 [ModalHost] 渲染）：
 * 其中 [momentDraftFlow] 作为独立 [StateFlow] 传入并在 [ModalHost] 内部按需收集，
 * 避免编辑器表单高频输入引发外层 [MainShell] 与各 Tab 重组。
 */
internal data class ShellModalBindings(
    val invite: PendingInviteLink? = null,
    val invitePreview: InvitePreviewUiState = InvitePreviewUiState(),
    val existingSpace: SpaceDTO? = null,
    val onDismissInvite: () -> Unit = {},
    val onAcceptInvite: () -> Unit = {},
    val onEnterExistingSpace: (SpaceDTO) -> Unit = {},
    val lightbox: LightboxUiState? = null,
    val onDismissLightbox: () -> Unit = {},
    val spaceSettings: SpaceSettingsUiState? = null,
    val spaceSettingsActions: SpaceSettingsActions = SpaceSettingsActions(),
    val billEditor: BillEditorUiState? = null,
    val billEditorActions: BillEditorActions = BillEditorActions(),
    val momentDraftFlow: StateFlow<MomentDraftUiState?> = EmptyMomentDraftFlow,
    val momentEditorActions: MomentEditorActions = MomentEditorActions(),
    val tripEditor: TripEditorUiState? = null,
    val tripEditorActions: TripEditorActions = TripEditorActions(),
)

/** 主界面外壳分发给顶栏与各 Tab 内容页的领域动作与全局加载态。 */
internal data class ShellContentActions(
    val onOpenLightbox: (List<MediaDTO>, Int) -> Unit = { _, _ -> },
    val onOpenSpaceSettings: ((SpaceSettingsTab) -> Unit)? = null,
    val onOpenBillEditor: ((defaultTripId: String?) -> Unit)? = null,
    val onDeleteBill: ((String) -> Unit)? = null,
    val onOpenNewMoment: ((defaultPlaceId: String?) -> Unit)? = null,
    val onEditMoment: ((MomentDTO) -> Unit)? = null,
    val onDeleteMoment: ((String) -> Unit)? = null,
    val onDeletePlace: ((String) -> Unit)? = null,
    val onPickCoordinate: ((LatLng) -> Unit)? = null,
    val onCancelPickCoordinate: (() -> Unit)? = null,
    val onOpenTripEditor: ((TripDTO?) -> Unit)? = null,
    val onStartPlayback: ((tripId: String, startIndex: Int, startMomentId: String?) -> Unit)? = null,
    val isSyncingRoutes: Boolean = false,
    val onSyncRoutes: (() -> Unit)? = null,
    val isSeedingDemo: Boolean = false,
    val onSeedDemo: (() -> Unit)? = null,
)

/**
 * 逐站回放外壳绑定包：低频 [isActive] 供 `MainShell` 隐藏悬浮壳与切回地图首页，
 * [uiStateFlow] 下沉至回放覆盖层，高频 [overlayFlow] / [slideProgressFlow] 分别下沉至地图与进度条绘制层，避免 30fps 重组扩散。
 */
internal data class ShellPlaybackBindings(
    val isActive: Boolean = false,
    val overlayFlow: StateFlow<PlaybackMapOverlay?> = EmptyPlaybackOverlayFlow,
    val uiStateFlow: StateFlow<TripPlaybackUiState?> = EmptyPlaybackUiStateFlow,
    val slideProgressFlow: StateFlow<Float> = EmptyPlaybackSlideProgressFlow,
    val actions: PlaybackUiActions = PlaybackUiActions(),
    val onPauseForLightbox: () -> Unit = {},
)

private val EmptyMomentDraftFlow: StateFlow<MomentDraftUiState?> = MutableStateFlow(null)
private val EmptyPlaybackOverlayFlow: StateFlow<PlaybackMapOverlay?> = MutableStateFlow(null)
private val EmptyPlaybackUiStateFlow: StateFlow<TripPlaybackUiState?> = MutableStateFlow(null)
private val EmptyPlaybackSlideProgressFlow: StateFlow<Float> = MutableStateFlow(0f)
