package cn.yokumi.ourtrips.core.state

import androidx.annotation.MainThread
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.common.ApplicationScope
import cn.yokumi.ourtrips.core.config.ServerConfig
import cn.yokumi.ourtrips.core.data.repository.AuthRepository
import cn.yokumi.ourtrips.core.data.repository.SpaceRepository
import cn.yokumi.ourtrips.core.deeplink.AppDeepLink
import cn.yokumi.ourtrips.core.deeplink.PendingInviteLink
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaLoader
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.UserDTO
import cn.yokumi.ourtrips.core.network.ApiError
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SessionState(
    val isBooting: Boolean = true,
    val user: UserDTO? = null,
    val spaces: List<SpaceDTO> = emptyList(),
    val allowRegistration: Boolean = true,
    val hasUsers: Boolean = true,
    val hasGlobalMapboxToken: Boolean = false,
    // 启动时恢复会话失败的提示，对应 iOS 的 errorBanner。
    val bootError: AppMessage? = null,
) {
    val isAuthenticated: Boolean
        get() = user != null
}

/** [SessionManager] 需要界面层处理的事项。 */
sealed interface SessionEvent {
    /** 已登录用户收到邀请深链，界面应弹出"受邀加入"确认层。 */
    data class InviteArrived(val invite: PendingInviteLink) : SessionEvent
}

/**
 * 账号会话。
 * 空间内的数据由 [ActiveSpaceStore] 负责；后者只通过事件把需要会话层处理的事项通知回来，依赖是单向的。
 * 状态只在主线程上读写：启动时由应用级主线程作用域调用，其余由界面层调用。
 */
@Singleton
@MainThread
class SessionManager @Inject constructor(
    private val authRepository: AuthRepository,
    private val spaceRepository: SpaceRepository,
    private val activeSpaceStore: ActiveSpaceStore,
    private val appMessages: AppMessages,
    private val mediaLoader: AuthenticatedMediaLoader,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(SessionState())
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<SessionEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<SessionEvent> = _events.asSharedFlow()

    // 未登录时收到的邀请深链：暂存到登录完成（对应 iOS 登录页展示邀请码；
    // Android 侧登录成功后自动弹出确认层，是否加入仍由用户确认）。
    private val _pendingInvite = MutableStateFlow<PendingInviteLink?>(null)
    val pendingInvite: StateFlow<PendingInviteLink?> = _pendingInvite.asStateFlow()

    // 启动会话恢复期间收到的深链。
    private var deferredDeepLink: AppDeepLink? = null

    private var isHandlingUnauthorized = false

    init {
        authRepository.setUnauthorizedHandler { handleUnauthorizedSession() }
        mediaLoader.setUnauthorizedHandler { handleUnauthorizedSession() }
        scope.launch {
            activeSpaceStore.events.collect { event ->
                when (event) {
                    ActiveSpaceEvent.Unauthorized -> handleUnauthorizedSession()

                    is ActiveSpaceEvent.SpaceMetadataChanged -> _state.update { current ->
                        current.copy(
                            spaces = current.spaces.map { space ->
                                if (space.id == event.space.id) event.space else space
                            },
                        )
                    }

                    is ActiveSpaceEvent.SpacesReplaced -> _state.update { current ->
                        current.copy(spaces = event.spaces)
                    }
                }
            }
        }
    }

    /** 用本地令牌向后端确认登录状态，并恢复到上次打开的空间。应用启动时调用。 */
    suspend fun boot() {
        _state.update { it.copy(isBooting = true, bootError = null) }
        val token = authRepository.loadSessionToken()
        authRepository.setApiToken(token)
        try {
            val me = authRepository.me()
            _state.update {
                it.copy(
                    allowRegistration = me.allowRegistration,
                    hasUsers = me.hasUsers,
                    hasGlobalMapboxToken = me.hasGlobalMapboxToken,
                )
            }
            val user = me.user
            if (user != null) {
                _state.update { it.copy(user = user, spaces = me.spaces) }
                val preferredSlug = authRepository.lastSpaceSlug(user.id)
                val slug = me.spaces.firstOrNull { it.slug == preferredSlug }?.slug
                    ?: me.spaces.firstOrNull()?.slug
                mediaLoader.setToken(token)
                if (slug != null) {
                    mediaLoader.setNamespace(origin = ServerConfig.currentOrigin, userId = user.id, spaceSlug = slug)
                    activeSpaceStore.activateSpace(slug = slug, userId = user.id)
                } else {
                    activeSpaceStore.clear()
                }
            } else {
                // 本地令牌已过期或无效：清除并回到未登录状态。
                mediaLoader.setToken(null)
                if (token != null) {
                    authRepository.clearSessionToken()
                    authRepository.setApiToken(null)
                }
                _state.update { it.copy(user = null, spaces = emptyList()) }
                activeSpaceStore.clear()
            }
        } catch (error: ApiError) {
            _state.update { it.copy(bootError = error.userMessage) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _state.update { it.copy(bootError = AppMessage.Plain(error.message ?: "")) }
        }
        _state.update { it.copy(isBooting = false) }
        // 处理在启动期间收到的深链。
        deferredDeepLink?.let { link ->
            deferredDeepLink = null
            applyDeepLink(link)
        }
    }

    /** 登录并建立会话。失败时抛出 [ApiError]，由调用方展示。 */
    suspend fun login(email: String, password: String) {
        val response = authRepository.login(email, password)
        completeAuthentication(response.user, response.spaces, response.token)
    }

    /** 注册并建立会话；带邀请码注册时直接进入被邀请加入的空间。失败时抛出 [ApiError]。 */
    suspend fun register(email: String, name: String, password: String, inviteCode: String?) {
        val response = authRepository.register(email, name, password, inviteCode)
        completeAuthentication(
            user = response.user,
            spaces = response.spaces,
            token = response.token,
            preferredSlug = response.defaultSpaceSlug,
        )
    }

    /** 已登录用户接受邀请，返回加入的空间 slug。 */
    suspend fun acceptInvite(code: String): String {
        val response = authRepository.acceptInvite(code)
        // 接受邀请后会切换空间并重建 MainRoute，放在应用级作用域中执行，避免页面销毁取消快照拉取。
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            _state.update { it.copy(spaces = response.spaces) }
            activeSpaceStore.selectSpace(response.spaceSlug)
        }.join()
        return response.spaceSlug
    }

    /** 创建新的组织空间并切换过去；跨路由重建时通过应用级作用域保证快照拉取不被取消。 */
    suspend fun createOrganization(name: String, description: String): SpaceDTO {
        val response = spaceRepository.createSpace(name = name, description = description)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (response.spaces.isNotEmpty()) {
                _state.update { it.copy(spaces = response.spaces) }
            }
            activeSpaceStore.selectSpace(response.space.slug)
        }.join()
        return response.space
    }

    /** 用写操作返回的最新空间列表同步本地会话状态。 */
    fun replaceSpaces(spaces: List<SpaceDTO>) {
        _state.update { it.copy(spaces = spaces) }
    }

    /** 退出登录：通知后端、清除令牌和本地缓存、回到未登录状态。 */
    suspend fun logout(skipServerRequest: Boolean = false) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val userId = _state.value.user?.id
            if (!skipServerRequest) {
                authRepository.logout()
            }
            authRepository.clearSessionToken()
            authRepository.setApiToken(null)
            if (userId != null) {
                spaceRepository.clearUserCache(userId)
                mediaLoader.clearNamespace(origin = ServerConfig.currentOrigin, userId = userId)
            }
            mediaLoader.setToken(null)
            _state.update { it.copy(user = null, spaces = emptyList()) }
            activeSpaceStore.clear()
            _pendingInvite.value = null
        }.join()
    }

    /** 带着仍然有效的令牌却被后端拒绝：提示并回到未登录状态。 */
    suspend fun handleUnauthorizedSession() {
        if (!_state.value.isAuthenticated || isHandlingUnauthorized) return
        isHandlingUnauthorized = true
        try {
            appMessages.emit(AppMessage.Resource(R.string.toast_session_expired))
            logout(skipServerRequest = true)
        } finally {
            isHandlingUnauthorized = false
        }
    }

    /**
     * 深链入口（由界面层把 intent 的链接转成 [AppDeepLink] 后调用）。
     * 启动会话恢复期间先暂存，boot 完成后应用最后一条。
     */
    fun handleDeepLink(link: AppDeepLink) {
        if (_state.value.isBooting) {
            deferredDeepLink = link
            return
        }
        applyDeepLink(link)
    }

    /** 清除未登录阶段暂存的邀请（登录页用户主动放弃时）。 */
    fun clearPendingInvite() {
        _pendingInvite.value = null
    }

    private fun applyDeepLink(link: AppDeepLink) {
        when (link) {
            is AppDeepLink.Invite -> {
                if (_state.value.user == null) {
                    _pendingInvite.value = link.invite
                } else {
                    _events.tryEmit(SessionEvent.InviteArrived(link.invite))
                }
            }

            is AppDeepLink.Space -> scope.launch {
                val spaces = _state.value.spaces
                if (_state.value.user == null) return@launch
                if (spaces.any { it.slug == link.slug }) {
                    activeSpaceStore.selectSpace(link.slug)
                } else {
                    appMessages.emit(AppMessage.Resource(R.string.toast_space_link_denied))
                }
            }
        }
    }

    private suspend fun completeAuthentication(
        user: UserDTO,
        spaces: List<SpaceDTO>,
        token: String?,
        preferredSlug: String? = null,
    ) {
        // 认证态更新会触发根导航弹出 AuthRoute 并销毁 AuthViewModel，
        // 后续的令牌落盘、首空间激活与待处理邀请转交必须运行在应用级作用域中。
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (!token.isNullOrEmpty()) {
                authRepository.saveSessionToken(token)
                authRepository.setApiToken(token)
            }
            _state.update { it.copy(user = user, spaces = spaces, bootError = null) }
            mediaLoader.setToken(token)

            val savedSlug = authRepository.lastSpaceSlug(user.id)
            val targetSlug = spaces.firstOrNull { it.slug == preferredSlug }?.slug
                ?: spaces.firstOrNull { it.slug == savedSlug }?.slug
                ?: spaces.firstOrNull()?.slug
            if (targetSlug != null) {
                mediaLoader.setNamespace(origin = ServerConfig.currentOrigin, userId = user.id, spaceSlug = targetSlug)
                activeSpaceStore.activateSpace(slug = targetSlug, userId = user.id)
            } else {
                activeSpaceStore.clear()
            }

            // 未登录阶段暂存的邀请在登录完成后转交界面层确认。
            _pendingInvite.value?.let { invite ->
                _pendingInvite.value = null
                _events.tryEmit(SessionEvent.InviteArrived(invite))
            }
        }.join()
    }
}
