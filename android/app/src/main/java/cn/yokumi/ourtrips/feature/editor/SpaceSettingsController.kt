package cn.yokumi.ourtrips.feature.editor

import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.data.repository.SpaceRepository
import cn.yokumi.ourtrips.core.model.PatchField
import cn.yokumi.ourtrips.core.model.UpdateSpaceRequest
import cn.yokumi.ourtrips.core.state.ActiveSpaceStore
import cn.yokumi.ourtrips.core.state.AppMessages
import cn.yokumi.ourtrips.core.state.SessionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 空间设置与协作领域控制器：托管空间常规设置、邀请码、成员移除、新建/加入组织与演示数据导入。 */
class SpaceSettingsController(
    private val scope: CoroutineScope,
    private val spaceRepository: SpaceRepository,
    private val sessionManager: SessionManager,
    private val activeSpaceStore: ActiveSpaceStore,
    private val appMessages: AppMessages,
) {
    private val _state = MutableStateFlow<SpaceSettingsUiState?>(null)
    val state: StateFlow<SpaceSettingsUiState?> = _state.asStateFlow()

    private val _isSeedingDemo = MutableStateFlow(false)
    val isSeedingDemo: StateFlow<Boolean> = _isSeedingDemo.asStateFlow()

    private var invitesJob: Job? = null
    private val guard = InFlightKeyGuard()

    /** 打开空间与设置抽屉；若当前是组织空间管理员则同时拉取邀请码列表。 */
    fun open(initialTab: SpaceSettingsTab = SpaceSettingsTab.GENERAL) {
        _state.value = SpaceSettingsUiState(
            selectedTab = initialTab,
            isSeedingDemo = _isSeedingDemo.value,
        )
        val currentSpace = activeSpaceStore.state.value.snapshot?.space
        if (currentSpace != null && currentSpace.isOrganization && currentSpace.isAdmin) {
            fetchInvites(currentSpace.slug)
        }
    }

    /** 关闭空间与设置抽屉。 */
    fun dismiss() {
        invitesJob?.cancel()
        _state.value = null
    }

    fun selectTab(tab: SpaceSettingsTab) {
        updateState { it.copy(selectedTab = tab, error = null, feedback = null) }
    }

    fun showFeedback(message: AppMessage) {
        updateState { it.copy(feedback = message, error = null) }
    }

    /** 保存当前空间的名称、简介与自定义 Mapbox Token（仅在用户修改 Token 时提交变更）。 */
    fun saveGeneral(name: String, description: String, mapboxToken: PatchField<String>) {
        val slug = activeSpaceStore.state.value.slug ?: return
        if (_state.value?.isSavingGeneral == true) return
        val cleanedName = name.trim()
        if (cleanedName.isEmpty()) return
        val cleanedDesc = description.trim()

        scope.launch {
            updateState { it.copy(isSavingGeneral = true, error = null, feedback = null) }
            runGuardedMutation(
                onUnauthorized = ::dismiss,
                onFailure = { msg -> updateState { it.copy(isSavingGeneral = false, error = msg) } },
            ) {
                val updatedSpaces = spaceRepository.updateSpace(
                    slug = slug,
                    payload = UpdateSpaceRequest(
                        name = cleanedName,
                        description = cleanedDesc,
                        mapboxToken = mapboxToken,
                    ),
                )
                sessionManager.replaceSpaces(updatedSpaces)
                activeSpaceStore.refresh()
                updateState {
                    it.copy(
                        isSavingGeneral = false,
                        feedback = AppMessage.Resource(R.string.space_settings_saved),
                    )
                }
            }
        }
    }

    /** 生成新组织邀请码并置顶到列表。 */
    fun createInvite(role: String, maxUses: Int?, expiresInDays: Int?) {
        val slug = activeSpaceStore.state.value.slug ?: return
        if (_state.value?.isCreatingInvite == true) return
        scope.launch {
            updateState { it.copy(isCreatingInvite = true, error = null, feedback = null) }
            runGuardedMutation(
                onUnauthorized = ::dismiss,
                onFailure = { msg -> updateState { it.copy(isCreatingInvite = false, error = msg) } },
            ) {
                val created = spaceRepository.createInvite(
                    slug = slug,
                    role = role,
                    maxUses = maxUses,
                    expiresInDays = expiresInDays,
                )
                updateState {
                    it.copy(
                        isCreatingInvite = false,
                        invites = listOf(created) + it.invites,
                        feedback = AppMessage.Resource(R.string.space_settings_invite_created, created.code),
                    )
                }
            }
        }
    }

    /** 撤销指定邀请码。 */
    fun revokeInvite(inviteId: String) {
        val slug = activeSpaceStore.state.value.slug ?: return
        val opKey = "invite:$inviteId"
        if (!guard.tryAcquire(opKey)) return
        scope.launch {
            updateState { it.copy(error = null, feedback = null) }
            try {
                runGuardedMutation(
                    onUnauthorized = ::dismiss,
                    onFailure = { msg -> updateState { it.copy(error = msg) } },
                ) {
                    spaceRepository.deleteInvite(slug = slug, inviteId = inviteId)
                    updateState { it.copy(invites = it.invites.filterNot { inv -> inv.id == inviteId }) }
                }
            } finally {
                guard.release(opKey)
            }
        }
    }

    /** 移除组织空间中的指定成员并刷新快照。 */
    fun removeMember(userId: String) {
        val slug = activeSpaceStore.state.value.slug ?: return
        val opKey = "member:$userId"
        if (!guard.tryAcquire(opKey)) return
        scope.launch {
            updateState { it.copy(error = null, feedback = null) }
            try {
                runGuardedMutation(
                    onUnauthorized = ::dismiss,
                    onFailure = { msg -> updateState { it.copy(error = msg) } },
                ) {
                    spaceRepository.removeMember(slug = slug, userId = userId)
                    activeSpaceStore.refresh()
                    updateState { it.copy(feedback = AppMessage.Resource(R.string.space_settings_member_removed)) }
                }
            } finally {
                guard.release(opKey)
            }
        }
    }

    /** 创建新的组织空间并切换过去。 */
    fun createOrganization(name: String, description: String) {
        if (_state.value?.isCreatingOrg == true) return
        val cleanedName = name.trim()
        if (cleanedName.isEmpty()) return
        val cleanedDesc = description.trim()
        scope.launch {
            updateState { it.copy(isCreatingOrg = true, error = null, feedback = null) }
            runGuardedMutation(
                onUnauthorized = ::dismiss,
                onFailure = { msg -> updateState { it.copy(isCreatingOrg = false, error = msg) } },
            ) {
                val created = sessionManager.createOrganization(name = cleanedName, description = cleanedDesc)
                appMessages.emit(AppMessage.Resource(R.string.toast_created_org, created.name))
                dismiss()
            }
        }
    }

    /** 在空间设置内输入邀请码直接加入组织空间。 */
    fun joinOrganizationByCode(rawCode: String) {
        if (_state.value?.isJoiningOrg == true) return
        val cleaned = rawCode.trim()
        if (cleaned.isEmpty()) return
        scope.launch {
            updateState { it.copy(isJoiningOrg = true, error = null, feedback = null) }
            runGuardedMutation(
                onUnauthorized = ::dismiss,
                onFailure = { msg -> updateState { it.copy(isJoiningOrg = false, error = msg) } },
            ) {
                sessionManager.acceptInvite(cleaned)
                appMessages.emit(AppMessage.Resource(R.string.toast_joined_org))
                dismiss()
            }
        }
    }

    /** 为当前空间导入演示旅程数据并刷新快照。 */
    fun seedDemo(dismissSettingsOnSuccess: Boolean = false) {
        val slug = activeSpaceStore.state.value.slug ?: return
        if (_isSeedingDemo.value) return
        scope.launch {
            _isSeedingDemo.value = true
            updateState { it.copy(isSeedingDemo = true, error = null, feedback = null) }
            runGuardedMutation(
                onUnauthorized = {
                    _isSeedingDemo.value = false
                    dismiss()
                },
                onFailure = { msg ->
                    _isSeedingDemo.value = false
                    if (_state.value != null) {
                        updateState { it.copy(isSeedingDemo = false, error = msg) }
                    } else {
                        appMessages.emit(msg)
                    }
                },
            ) {
                spaceRepository.seedDemo(slug)
                activeSpaceStore.refresh()
                appMessages.emit(AppMessage.Resource(R.string.toast_demo_seeded))
                _isSeedingDemo.value = false
                if (dismissSettingsOnSuccess) {
                    dismiss()
                } else {
                    updateState { it.copy(isSeedingDemo = false) }
                }
            }
        }
    }

    private fun fetchInvites(slug: String) {
        invitesJob?.cancel()
        invitesJob = scope.launch {
            updateState { it.copy(isLoadingInvites = true) }
            try {
                val list = spaceRepository.listInvites(slug)
                updateState { it.copy(isLoadingInvites = false, invites = list) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                updateState { it.copy(isLoadingInvites = false) }
            }
        }
    }

    private fun updateState(transform: (SpaceSettingsUiState) -> SpaceSettingsUiState) {
        _state.update { current -> current?.let(transform) }
    }
}
