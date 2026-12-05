package cn.yokumi.ourtrips.feature.root

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.data.repository.AuthRepository
import cn.yokumi.ourtrips.core.data.repository.SpaceRepository
import cn.yokumi.ourtrips.core.deeplink.PendingInviteLink
import cn.yokumi.ourtrips.core.model.CreateBillRequest
import cn.yokumi.ourtrips.core.model.InvitePreviewDTO
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.UpdateSpaceRequest
import cn.yokumi.ourtrips.core.network.ApiError
import cn.yokumi.ourtrips.core.state.ActiveSpaceStore
import cn.yokumi.ourtrips.core.state.AppMessages
import cn.yokumi.ourtrips.core.state.SessionEvent
import cn.yokumi.ourtrips.core.state.SessionManager
import cn.yokumi.ourtrips.core.state.SessionState
import cn.yokumi.ourtrips.feature.editor.BillEditorUiState
import cn.yokumi.ourtrips.feature.editor.SpaceSettingsTab
import cn.yokumi.ourtrips.feature.editor.SpaceSettingsUiState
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
    /** 非空时由 [ModalHost] 弹出"空间与设置"底部抽屉。 */
    val spaceSettings: SpaceSettingsUiState? = null,
    /** 非空时由 [ModalHost] 弹出"记一笔花销"底部抽屉。 */
    val billEditor: BillEditorUiState? = null,
    /** 空空间导入演示旅程的全局加载态（供地图欢迎卡与设置抽屉共用）。 */
    val isSeedingDemo: Boolean = false,
)

/**
 * 主界面外壳的状态与动作：全局模态（受邀加入确认层、照片灯箱、空间与设置）与它们背后的业务动作。
 * 深链邀请通过 [SessionManager.events] 到达；模态挂在主外壳上，离开主界面自动销毁。
 */
@HiltViewModel
class AppShellViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val spaceRepository: SpaceRepository,
    private val sessionManager: SessionManager,
    private val activeSpaceStore: ActiveSpaceStore,
    private val appMessages: AppMessages,
) : ViewModel() {
    val sessionState: StateFlow<SessionState> = sessionManager.state

    private val _uiState = MutableStateFlow(ShellUiState())
    val uiState: StateFlow<ShellUiState> = _uiState.asStateFlow()

    private var previewJob: Job? = null
    private var invitesJob: Job? = null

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

    /** 打开空间与设置抽屉；若当前是组织空间管理员则同时拉取邀请码列表。 */
    fun openSpaceSettings(initialTab: SpaceSettingsTab = SpaceSettingsTab.GENERAL) {
        _uiState.update { current ->
            current.copy(
                spaceSettings = SpaceSettingsUiState(
                    selectedTab = initialTab,
                    isSeedingDemo = current.isSeedingDemo,
                ),
            )
        }
        val currentSpace = activeSpaceStore.state.value.snapshot?.space
        if (currentSpace != null && currentSpace.isOrganization && currentSpace.isAdmin) {
            fetchInvites(currentSpace.slug)
        }
    }

    /** 关闭空间与设置抽屉。 */
    fun dismissSpaceSettings() {
        invitesJob?.cancel()
        _uiState.update { it.copy(spaceSettings = null) }
    }

    /** 打开账单编辑器抽屉。 */
    fun openBillEditor(defaultTripId: String? = null, defaultDateKey: String? = null) {
        if (!activeSpaceStore.isActiveSpaceReady) return
        _uiState.update {
            it.copy(
                billEditor = BillEditorUiState(
                    defaultTripId = defaultTripId,
                    defaultDateKey = defaultDateKey,
                ),
            )
        }
    }

    /** 关闭账单编辑器抽屉。 */
    fun dismissBillEditor() {
        _uiState.update { it.copy(billEditor = null) }
    }

    /** 提交新建账单并刷新空间快照。 */
    fun saveBill(payload: CreateBillRequest) {
        val slug = activeSpaceStore.state.value.slug ?: return
        if (_uiState.value.billEditor?.isSaving == true) return
        viewModelScope.launch {
            _uiState.update { it.copy(billEditor = it.billEditor?.copy(isSaving = true, error = null)) }
            try {
                spaceRepository.createBill(slug = slug, payload = payload)
                activeSpaceStore.refresh()
                appMessages.emit(AppMessage.Resource(R.string.toast_bill_saved))
                dismissBillEditor()
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    dismissBillEditor()
                } else {
                    _uiState.update {
                        it.copy(billEditor = it.billEditor?.copy(isSaving = false, error = error.userMessage))
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        billEditor = it.billEditor?.copy(
                            isSaving = false,
                            error = AppMessage.Plain(error.message.orEmpty()),
                        ),
                    )
                }
            }
        }
    }

    /** 删除指定账单并刷新空间快照。 */
    fun deleteBill(billId: String) {
        val slug = activeSpaceStore.state.value.slug ?: return
        viewModelScope.launch {
            try {
                spaceRepository.deleteBill(slug = slug, billId = billId)
                activeSpaceStore.refresh()
                appMessages.emit(AppMessage.Resource(R.string.toast_bill_deleted))
            } catch (error: ApiError) {
                if (!error.isUnauthorized) {
                    appMessages.emit(error.userMessage)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                appMessages.emit(AppMessage.Plain(error.message.orEmpty()))
            }
        }
    }

    fun selectSpaceSettingsTab(tab: SpaceSettingsTab) {
        updateSpaceSettings { it.copy(selectedTab = tab, error = null, feedback = null) }
    }

    fun showSpaceSettingsFeedback(message: AppMessage) {
        updateSpaceSettings { it.copy(feedback = message, error = null) }
    }

    /** 保存当前空间的名称、简介与自定义 Mapbox Token。 */
    fun saveSpaceSettings(name: String, description: String, mapboxToken: String) {
        val slug = activeSpaceStore.state.value.slug ?: return
        val cleanedName = name.trim()
        if (cleanedName.isEmpty()) return
        val cleanedDesc = description.trim()
        val cleanedToken = mapboxToken.trim()

        viewModelScope.launch {
            updateSpaceSettings { it.copy(isSavingGeneral = true, error = null, feedback = null) }
            try {
                val updatedSpaces = spaceRepository.updateSpace(
                    slug = slug,
                    payload = UpdateSpaceRequest(
                        name = cleanedName,
                        description = cleanedDesc,
                        mapboxToken = cleanedToken.ifEmpty { null },
                        clearMapboxToken = cleanedToken.isEmpty(),
                    ),
                )
                sessionManager.replaceSpaces(updatedSpaces)
                activeSpaceStore.refresh()
                updateSpaceSettings {
                    it.copy(
                        isSavingGeneral = false,
                        feedback = AppMessage.Resource(R.string.space_settings_saved),
                    )
                }
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    dismissSpaceSettings()
                } else {
                    updateSpaceSettings { it.copy(isSavingGeneral = false, error = error.userMessage) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateSpaceSettings {
                    it.copy(isSavingGeneral = false, error = AppMessage.Plain(error.message.orEmpty()))
                }
            }
        }
    }

    /** 生成新组织邀请码并置顶到列表。 */
    fun createInvite(role: String, maxUses: Int?, expiresInDays: Int?) {
        val slug = activeSpaceStore.state.value.slug ?: return
        viewModelScope.launch {
            updateSpaceSettings { it.copy(isCreatingInvite = true, error = null, feedback = null) }
            try {
                val created = spaceRepository.createInvite(
                    slug = slug,
                    role = role,
                    maxUses = maxUses,
                    expiresInDays = expiresInDays,
                )
                updateSpaceSettings {
                    it.copy(
                        isCreatingInvite = false,
                        invites = listOf(created) + it.invites,
                        feedback = AppMessage.Resource(R.string.space_settings_invite_created, created.code),
                    )
                }
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    dismissSpaceSettings()
                } else {
                    updateSpaceSettings { it.copy(isCreatingInvite = false, error = error.userMessage) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateSpaceSettings {
                    it.copy(isCreatingInvite = false, error = AppMessage.Plain(error.message.orEmpty()))
                }
            }
        }
    }

    /** 撤销指定邀请码。 */
    fun revokeInvite(inviteId: String) {
        val slug = activeSpaceStore.state.value.slug ?: return
        viewModelScope.launch {
            updateSpaceSettings { it.copy(error = null, feedback = null) }
            try {
                spaceRepository.deleteInvite(slug = slug, inviteId = inviteId)
                updateSpaceSettings { it.copy(invites = it.invites.filterNot { inv -> inv.id == inviteId }) }
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    dismissSpaceSettings()
                } else {
                    updateSpaceSettings { it.copy(error = error.userMessage) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateSpaceSettings { it.copy(error = AppMessage.Plain(error.message.orEmpty())) }
            }
        }
    }

    /** 移除组织空间中的指定成员并刷新快照。 */
    fun removeMember(userId: String) {
        val slug = activeSpaceStore.state.value.slug ?: return
        viewModelScope.launch {
            updateSpaceSettings { it.copy(error = null, feedback = null) }
            try {
                spaceRepository.removeMember(slug = slug, userId = userId)
                activeSpaceStore.refresh()
                updateSpaceSettings {
                    it.copy(feedback = AppMessage.Resource(R.string.space_settings_member_removed))
                }
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    dismissSpaceSettings()
                } else {
                    updateSpaceSettings { it.copy(error = error.userMessage) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateSpaceSettings { it.copy(error = AppMessage.Plain(error.message.orEmpty())) }
            }
        }
    }

    /** 创建新的组织空间并切换过去。 */
    fun createOrganization(name: String, description: String) {
        val cleanedName = name.trim()
        if (cleanedName.isEmpty()) return
        val cleanedDesc = description.trim()
        viewModelScope.launch {
            updateSpaceSettings { it.copy(isCreatingOrg = true, error = null, feedback = null) }
            try {
                val created = sessionManager.createOrganization(name = cleanedName, description = cleanedDesc)
                appMessages.emit(AppMessage.Resource(R.string.toast_created_org, created.name))
                dismissSpaceSettings()
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    dismissSpaceSettings()
                } else {
                    updateSpaceSettings { it.copy(isCreatingOrg = false, error = error.userMessage) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateSpaceSettings {
                    it.copy(isCreatingOrg = false, error = AppMessage.Plain(error.message.orEmpty()))
                }
            }
        }
    }

    /** 在空间设置内输入邀请码直接加入组织空间。 */
    fun joinOrganizationByCode(rawCode: String) {
        val cleaned = rawCode.trim()
        if (cleaned.isEmpty()) return
        viewModelScope.launch {
            updateSpaceSettings { it.copy(isJoiningOrg = true, error = null, feedback = null) }
            try {
                sessionManager.acceptInvite(cleaned)
                appMessages.emit(AppMessage.Resource(R.string.toast_joined_org))
                dismissSpaceSettings()
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    dismissSpaceSettings()
                } else {
                    updateSpaceSettings { it.copy(isJoiningOrg = false, error = error.userMessage) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateSpaceSettings {
                    it.copy(isJoiningOrg = false, error = AppMessage.Plain(error.message.orEmpty()))
                }
            }
        }
    }

    /** 为当前空间导入演示旅程数据并刷新快照。 */
    fun seedDemo(dismissSettingsOnSuccess: Boolean = false) {
        val slug = activeSpaceStore.state.value.slug ?: return
        if (_uiState.value.isSeedingDemo) return
        viewModelScope.launch {
            _uiState.update { current ->
                current.copy(
                    isSeedingDemo = true,
                    spaceSettings = current.spaceSettings?.copy(
                        isSeedingDemo = true,
                        error = null,
                        feedback = null,
                    ),
                )
            }
            try {
                spaceRepository.seedDemo(slug)
                activeSpaceStore.refresh()
                appMessages.emit(AppMessage.Resource(R.string.toast_demo_seeded))
                _uiState.update { current ->
                    current.copy(
                        isSeedingDemo = false,
                        spaceSettings = if (dismissSettingsOnSuccess) {
                            null
                        } else {
                            current.spaceSettings?.copy(isSeedingDemo = false)
                        },
                    )
                }
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    _uiState.update { it.copy(isSeedingDemo = false, spaceSettings = null) }
                } else {
                    if (_uiState.value.spaceSettings != null) {
                        _uiState.update { current ->
                            current.copy(
                                isSeedingDemo = false,
                                spaceSettings = current.spaceSettings?.copy(
                                    isSeedingDemo = false,
                                    error = error.userMessage,
                                ),
                            )
                        }
                    } else {
                        _uiState.update { it.copy(isSeedingDemo = false) }
                        appMessages.emit(error.userMessage)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val msg = AppMessage.Plain(error.message.orEmpty())
                if (_uiState.value.spaceSettings != null) {
                    _uiState.update { current ->
                        current.copy(
                            isSeedingDemo = false,
                            spaceSettings = current.spaceSettings?.copy(isSeedingDemo = false, error = msg),
                        )
                    }
                } else {
                    _uiState.update { it.copy(isSeedingDemo = false) }
                    appMessages.emit(msg)
                }
            }
        }
    }

    private fun fetchInvites(slug: String) {
        invitesJob?.cancel()
        invitesJob = viewModelScope.launch {
            updateSpaceSettings { it.copy(isLoadingInvites = true) }
            try {
                val list = spaceRepository.listInvites(slug)
                updateSpaceSettings { it.copy(isLoadingInvites = false, invites = list) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                updateSpaceSettings { it.copy(isLoadingInvites = false) }
            }
        }
    }

    private fun updateSpaceSettings(transform: (SpaceSettingsUiState) -> SpaceSettingsUiState) {
        _uiState.update { current ->
            val settings = current.spaceSettings ?: return@update current
            current.copy(spaceSettings = transform(settings))
        }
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
