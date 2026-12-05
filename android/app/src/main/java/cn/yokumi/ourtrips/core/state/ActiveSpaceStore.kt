package cn.yokumi.ourtrips.core.state

import androidx.annotation.MainThread
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.common.ApplicationScope
import cn.yokumi.ourtrips.core.config.ServerConfig
import cn.yokumi.ourtrips.core.data.preferences.LastSpaceStore
import cn.yokumi.ourtrips.core.data.repository.SpaceRepository
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaLoader
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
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

/** [ActiveSpaceStore] 需要会话层处理的事项。 */
sealed interface ActiveSpaceEvent {
    /** 带着仍然有效的令牌发起请求却被拒绝（401），会话已失效。 */
    data object Unauthorized : ActiveSpaceEvent

    /** 快照刷新成功，空间元数据（名称、成员数等）可能有更新。 */
    data class SpaceMetadataChanged(val space: SpaceDTO) : ActiveSpaceEvent

    /** 失去某个空间的访问权限（403）后重新拉取到的空间列表。 */
    data class SpacesReplaced(val spaces: List<SpaceDTO>) : ActiveSpaceEvent
}

data class ActiveSpaceState(
    val slug: String? = null,
    val snapshot: SpaceSnapshotDTO? = null,
    val loadError: AppMessage? = null,
    val isRefreshing: Boolean = false,
) {
    /** 仅当已加载的快照确实属于当前空间时为 true；写操作以此为前提。 */
    val isActiveSpaceReady: Boolean
        get() = slug != null && snapshot?.space?.slug == slug
}

/**
 * 当前空间及其快照。
 * 切换空间时先让旧状态失效，再用磁盘缓存即时渲染，最后拉取最新快照；
 * 任何迟到的响应只要与当前代序或空间对不上，都会被丢弃，旧空间的数据不会出现在新空间名下。
 * 状态只在主线程上读写：公开方法由界面层或注入的主线程作用域调用。
 */
@Singleton
@MainThread
class ActiveSpaceStore @Inject constructor(
    private val spaceRepository: SpaceRepository,
    private val lastSpaceStore: LastSpaceStore,
    private val appMessages: AppMessages,
    private val mediaLoader: AuthenticatedMediaLoader,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(ActiveSpaceState())
    val state: StateFlow<ActiveSpaceState> = _state.asStateFlow()

    // 每次切换或清空空间递增；界面层用它作为 key，让各 Tab 的局部状态随空间一起重置。
    private val _sessionRevision = MutableStateFlow(0)
    val sessionRevision: StateFlow<Int> = _sessionRevision.asStateFlow()

    private val _events = MutableSharedFlow<ActiveSpaceEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<ActiveSpaceEvent> = _events.asSharedFlow()

    private var switchGeneration = 0
    private var refreshGeneration = 0
    private var userId: String? = null

    val isActiveSpaceReady: Boolean
        get() = _state.value.isActiveSpaceReady

    /** 切换到指定空间并加载其快照；任务运行在应用级作用域，不因调用方页面退出而取消。 */
    suspend fun selectSpace(slug: String) = runInStoreScope {
        val current = _state.value
        if (current.slug == slug && current.snapshot?.space?.slug == slug) {
            refreshInternal(slug = slug, expectedGeneration = switchGeneration)
            return@runInStoreScope
        }
        val userId = userId ?: return@runInStoreScope
        activateSpaceInternal(slug = slug, userId = userId)
    }

    /** 让 [slug] 成为当前空间：旧状态立即失效，随后加载缓存并刷新。 */
    suspend fun activateSpace(slug: String, userId: String) = runInStoreScope {
        activateSpaceInternal(slug = slug, userId = userId)
    }

    /** 重新拉取当前空间的快照；写操作成功后调用。 */
    suspend fun refresh() = runInStoreScope {
        val slug = _state.value.slug ?: return@runInStoreScope
        refreshInternal(slug = slug, expectedGeneration = switchGeneration)
    }

    private suspend fun runInStoreScope(block: suspend () -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { block() }.join()
    }

    private suspend fun activateSpaceInternal(slug: String, userId: String) {
        _sessionRevision.update { it + 1 }
        switchGeneration += 1
        val generation = switchGeneration
        this.userId = userId
        mediaLoader.setNamespace(origin = ServerConfig.currentOrigin, userId = userId, spaceSlug = slug)
        applySnapshot(snapshot = null, slug = slug)

        val cached = spaceRepository.cachedSnapshot(userId = userId, slug = slug)
        if (!isCurrent(generation, slug)) return
        if (cached != null) {
            applySnapshot(snapshot = cached, slug = slug)
        }

        refreshInternal(slug = slug, expectedGeneration = generation)
    }

    /** 登出或会话失效时清空当前空间，并让所有在途的加载结果作废。 */
    fun clear() {
        switchGeneration += 1
        refreshGeneration += 1
        _sessionRevision.update { it + 1 }
        userId = null
        // 整体回到初始状态。在途的刷新回来后不会再清除 isRefreshing，所以这里不能沿用旧状态。
        _state.value = ActiveSpaceState()
    }

    private suspend fun refreshInternal(slug: String, expectedGeneration: Int) {
        val userId = userId ?: return
        refreshGeneration += 1
        val requestGeneration = refreshGeneration
        _state.update { it.copy(isRefreshing = true) }
        try {
            val fresh = spaceRepository.fetchSnapshot(slug = slug)
            if (!isCurrent(expectedGeneration, slug)) return
            applySnapshot(snapshot = fresh, slug = slug)
            spaceRepository.cacheSnapshot(snapshot = fresh, userId = userId, slug = slug)
            lastSpaceStore.set(origin = ServerConfig.currentOrigin, userId = userId, slug = slug)
            _events.tryEmit(ActiveSpaceEvent.SpaceMetadataChanged(fresh.space))
        } catch (error: ApiError) {
            if (!isCurrent(expectedGeneration, slug)) return
            if (_state.value.snapshot == null && !error.isUnauthorized) {
                _state.update { it.copy(loadError = error.userMessage) }
            }
            handleApiError(error, failedSpaceSlug = slug)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (!isCurrent(expectedGeneration, slug)) return
            if (_state.value.snapshot == null) {
                _state.update { it.copy(loadError = AppMessage.Plain(error.message ?: "")) }
            }
            appMessages.emit(AppMessage.Plain(error.message ?: ""))
        } finally {
            if (refreshGeneration == requestGeneration) {
                _state.update { it.copy(isRefreshing = false) }
            }
        }
    }

    private fun isCurrent(expectedGeneration: Int, slug: String): Boolean =
        switchGeneration == expectedGeneration && _state.value.slug == slug

    private fun applySnapshot(snapshot: SpaceSnapshotDTO?, slug: String?) {
        _state.update { ActiveSpaceState(slug = slug, snapshot = snapshot, isRefreshing = it.isRefreshing) }
    }

    // 与 iOS 的 handleAPIError 一致。
    private suspend fun handleApiError(error: ApiError, failedSpaceSlug: String) {
        if (error.isUnauthorized) {
            _events.tryEmit(ActiveSpaceEvent.Unauthorized)
            return
        }
        if (error.isForbidden) {
            val userId = userId
            if (userId != null) {
                spaceRepository.removeCachedSpace(userId = userId, slug = failedSpaceSlug)
                val refreshed = try {
                    spaceRepository.listSpaces()
                } catch (listError: ApiError) {
                    null
                }
                if (refreshed != null) {
                    _events.tryEmit(ActiveSpaceEvent.SpacesReplaced(refreshed))
                    val fallback = refreshed.firstOrNull { it.slug != failedSpaceSlug } ?: refreshed.firstOrNull()
                    if (fallback != null) {
                        appMessages.emit(AppMessage.Resource(R.string.toast_lost_space_access, fallback.name))
                        activateSpaceInternal(slug = fallback.slug, userId = userId)
                        return
                    }
                }
            }
        }
        appMessages.emit(error.userMessage)
    }
}
