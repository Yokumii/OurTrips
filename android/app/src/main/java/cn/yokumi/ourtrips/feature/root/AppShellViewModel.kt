package cn.yokumi.ourtrips.feature.root

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.common.ApplicationScope
import cn.yokumi.ourtrips.core.data.repository.AuthRepository
import cn.yokumi.ourtrips.core.data.repository.SpaceRepository
import cn.yokumi.ourtrips.core.deeplink.PendingInviteLink
import cn.yokumi.ourtrips.core.media.MediaCacheSeeder
import cn.yokumi.ourtrips.core.media.PhotoUploadPreparer
import cn.yokumi.ourtrips.core.model.InvitePreviewDTO
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.state.ActiveSpaceStore
import cn.yokumi.ourtrips.core.state.AppMessages
import cn.yokumi.ourtrips.core.state.SessionEvent
import cn.yokumi.ourtrips.core.state.SessionManager
import cn.yokumi.ourtrips.core.state.SessionState
import cn.yokumi.ourtrips.feature.editor.MomentMutationController
import cn.yokumi.ourtrips.feature.editor.SpaceSettingsController
import cn.yokumi.ourtrips.feature.editor.TripAndBillController
import cn.yokumi.ourtrips.feature.editor.runGuardedMutation
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** "受邀加入"确认层的展示状态，对应 iOS InviteArrivalSheet 的加载/预览/错误三态。 */
data class InvitePreviewUiState(
    val isLoading: Boolean = true,
    val preview: InvitePreviewDTO? = null,
    val error: AppMessage? = null,
    val isAccepting: Boolean = false,
)

/** 全局照片灯箱展示状态。 */
data class LightboxUiState(val media: List<MediaDTO>, val initialIndex: Int = 0)

/** 主界面外壳的基础模态状态（邀请确认与照片灯箱）；高频编辑器状态由各领域控制器独立持有。 */
data class ShellUiState(
    /** 非空时由 [ModalHost] 弹出"受邀加入"确认层。 */
    val invite: PendingInviteLink? = null,
    val invitePreview: InvitePreviewUiState = InvitePreviewUiState(),
    /** 非空时由 [ModalHost] 弹出全屏照片灯箱。 */
    val lightbox: LightboxUiState? = null,
)

/**
 * 主界面外壳的协调 ViewModel：
 * 直接托管邀请到达预览与照片灯箱，并组合 [spaceSettings]、[moments]、[tripsAndBills] 三个领域控制器，
 * 将各编辑器状态隔离在独立状态流中，避免表单输入触发整棵主外壳树重组。
 */
@HiltViewModel
class AppShellViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    spaceRepository: SpaceRepository,
    private val sessionManager: SessionManager,
    private val activeSpaceStore: ActiveSpaceStore,
    private val appMessages: AppMessages,
    photoPreparer: PhotoUploadPreparer,
    mediaCacheSeeder: MediaCacheSeeder,
    @ApplicationScope applicationScope: CoroutineScope,
) : ViewModel() {
    val sessionState: StateFlow<SessionState> = sessionManager.state

    private val _uiState = MutableStateFlow(ShellUiState())
    val uiState: StateFlow<ShellUiState> = _uiState.asStateFlow()

    val spaceSettings = SpaceSettingsController(
        scope = viewModelScope,
        spaceRepository = spaceRepository,
        sessionManager = sessionManager,
        activeSpaceStore = activeSpaceStore,
        appMessages = appMessages,
    )

    val moments = MomentMutationController(
        scope = viewModelScope,
        applicationScope = applicationScope,
        spaceRepository = spaceRepository,
        activeSpaceStore = activeSpaceStore,
        appMessages = appMessages,
        photoPreparer = photoPreparer,
        mediaCacheSeeder = mediaCacheSeeder,
    )

    val tripsAndBills = TripAndBillController(
        scope = viewModelScope,
        spaceRepository = spaceRepository,
        activeSpaceStore = activeSpaceStore,
        appMessages = appMessages,
    )

    private var previewJob: Job? = null

    init {
        viewModelScope.launch {
            sessionManager.events.collect { event ->
                when (event) {
                    is SessionEvent.InviteArrived -> showInvite(event.invite)
                }
            }
        }
    }

    /** 打开全屏照片灯箱。 */
    fun openLightbox(media: List<MediaDTO>, initialIndex: Int = 0) {
        if (media.isEmpty()) return
        val safeIndex = initialIndex.coerceIn(0, media.lastIndex)
        _uiState.update { it.copy(lightbox = LightboxUiState(media = media, initialIndex = safeIndex)) }
    }

    /** 关闭全屏照片灯箱。 */
    fun dismissLightbox() {
        _uiState.update { it.copy(lightbox = null) }
    }

    /** 关闭邀请确认层。 */
    fun dismissInvite() {
        previewJob?.cancel()
        _uiState.update { it.copy(invite = null, invitePreview = InvitePreviewUiState()) }
    }

    /** 接受邀请并进入对应空间；失败时把错误留在确认层内展示。 */
    fun acceptInvite() {
        val invite = _uiState.value.invite ?: return
        val preview = _uiState.value.invitePreview.preview ?: return
        if (_uiState.value.invitePreview.isAccepting) return
        viewModelScope.launch {
            _uiState.update { it.copy(invitePreview = it.invitePreview.copy(isAccepting = true, error = null)) }
            runGuardedMutation(
                onUnauthorized = ::dismissInvite,
                onFailure = { msg ->
                    _uiState.update { it.copy(invitePreview = it.invitePreview.copy(isAccepting = false, error = msg)) }
                },
            ) {
                sessionManager.acceptInvite(invite.code)
                appMessages.emit(AppMessage.Resource(R.string.toast_joined_space, preview.spaceName))
                dismissInvite()
            }
        }
    }

    /** 已经是该空间成员：直接切换过去。 */
    fun enterExistingSpace(space: SpaceDTO) {
        viewModelScope.launch {
            activeSpaceStore.selectSpace(space.slug)
            appMessages.emit(AppMessage.Resource(R.string.toast_switched_space, space.name))
            dismissInvite()
        }
    }

    /** 预览指向的空间若已在本账号名下，则显示"直接进入"而不是"接受邀请"。 */
    fun existingSpaceFor(preview: InvitePreviewDTO): SpaceDTO? =
        sessionManager.state.value.spaces.firstOrNull { it.slug == preview.spaceSlug }

    override fun onCleared() {
        moments.cleanupOrphans()
        super.onCleared()
    }

    private fun showInvite(invite: PendingInviteLink) {
        previewJob?.cancel()
        _uiState.update {
            it.copy(invite = invite, invitePreview = InvitePreviewUiState(isLoading = true))
        }
        previewJob = viewModelScope.launch {
            runGuardedMutation(
                onFailure = { msg ->
                    _uiState.update { it.copy(invitePreview = InvitePreviewUiState(isLoading = false, error = msg)) }
                },
            ) {
                val preview = authRepository.previewInvite(invite.code)
                _uiState.update { it.copy(invitePreview = InvitePreviewUiState(isLoading = false, preview = preview)) }
            }
        }
    }
}
