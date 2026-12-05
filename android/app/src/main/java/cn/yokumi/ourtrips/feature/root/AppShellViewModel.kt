package cn.yokumi.ourtrips.feature.root

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.data.repository.AuthRepository
import cn.yokumi.ourtrips.core.deeplink.PendingInviteLink
import cn.yokumi.ourtrips.core.model.InvitePreviewDTO
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.network.ApiError
import cn.yokumi.ourtrips.core.state.ActiveSpaceStore
import cn.yokumi.ourtrips.core.state.AppMessages
import cn.yokumi.ourtrips.core.state.SessionEvent
import cn.yokumi.ourtrips.core.state.SessionManager
import cn.yokumi.ourtrips.core.state.SessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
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

/** 主界面外壳的模态状态；编辑器等模态迁移后在此逐个加入。 */
data class ShellUiState(
    /** 非空时由 [ModalHost] 弹出"受邀加入"确认层。 */
    val invite: PendingInviteLink? = null,
    val invitePreview: InvitePreviewUiState = InvitePreviewUiState(),
    /** 非空时由 [ModalHost] 弹出全屏照片灯箱。 */
    val lightbox: LightboxUiState? = null,
)

/**
 * 主界面外壳的状态与动作：全局模态（当前为受邀加入确认层）与它们背后的业务动作。
 * 深链邀请通过 [SessionManager.events] 到达；模态挂在主外壳上，离开主界面自动销毁。
 */
@HiltViewModel
class AppShellViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val sessionManager: SessionManager,
    private val activeSpaceStore: ActiveSpaceStore,
    private val appMessages: AppMessages,
) : ViewModel() {
    val sessionState: StateFlow<SessionState> = sessionManager.state

    private val _uiState = MutableStateFlow(ShellUiState())
    val uiState: StateFlow<ShellUiState> = _uiState.asStateFlow()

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
            try {
                sessionManager.acceptInvite(invite.code)
                appMessages.emit(AppMessage.Resource(R.string.toast_joined_space, preview.spaceName))
                dismissInvite()
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    // 会话已由网络层失效回调处理；本层随之关闭。
                    dismissInvite()
                } else {
                    _uiState.update {
                        it.copy(invitePreview = it.invitePreview.copy(isAccepting = false, error = error.userMessage))
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        invitePreview = it.invitePreview.copy(
                            isAccepting = false,
                            error = AppMessage.Plain(error.message.orEmpty()),
                        ),
                    )
                }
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

    private fun showInvite(invite: PendingInviteLink) {
        previewJob?.cancel()
        _uiState.update {
            it.copy(invite = invite, invitePreview = InvitePreviewUiState(isLoading = true))
        }
        previewJob = viewModelScope.launch {
            try {
                val preview = authRepository.previewInvite(invite.code)
                _uiState.update { it.copy(invitePreview = InvitePreviewUiState(isLoading = false, preview = preview)) }
            } catch (error: ApiError) {
                _uiState.update {
                    it.copy(invitePreview = InvitePreviewUiState(isLoading = false, error = error.userMessage))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        invitePreview = InvitePreviewUiState(
                            isLoading = false,
                            error = AppMessage.Plain(error.message.orEmpty()),
                        ),
                    )
                }
            }
        }
    }

    /** 预览指向的空间若已在本账号名下，则显示"直接进入"而不是"接受邀请"。 */
    fun existingSpaceFor(preview: InvitePreviewDTO): SpaceDTO? =
        sessionManager.state.value.spaces.firstOrNull { it.slug == preview.spaceSlug }
}
