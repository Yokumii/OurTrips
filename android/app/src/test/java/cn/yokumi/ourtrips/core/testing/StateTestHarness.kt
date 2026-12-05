@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package cn.yokumi.ourtrips.core.testing

import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.data.cache.SnapshotCache
import cn.yokumi.ourtrips.core.data.repository.AuthRepository
import cn.yokumi.ourtrips.core.data.repository.SpaceRepository
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaLoader
import cn.yokumi.ourtrips.core.network.OurTripsJson
import cn.yokumi.ourtrips.core.state.ActiveSpaceEvent
import cn.yokumi.ourtrips.core.state.ActiveSpaceStore
import cn.yokumi.ourtrips.core.state.AppMessages
import cn.yokumi.ourtrips.core.state.SessionEvent
import cn.yokumi.ourtrips.core.state.SessionManager
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondOk
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher

/**
 * 状态层的测试夹具：网络、令牌存储和"上次打开的空间"记录用内存替身
 * （后两者在 Windows 上无法对同一个 DataStore 文件重复写入），
 * 磁盘缓存、数据仓库和两个状态持有者都用真实实现，测到的是它们实际的协作逻辑。
 * [messages]、[events] 与 [sessionEvents] 记录夹具创建之后收到的全部提示与事件。
 */
class StateTestHarness(scope: TestScope, cacheDirectory: File, dispatcher: CoroutineDispatcher) {
    val api = FakeApiClient()
    val sessionStore = FakeSessionStore()
    val lastSpaceStore = FakeLastSpaceStore()
    val appMessages = AppMessages()

    val snapshotCache = SnapshotCache(
        baseDirectory = File(cacheDirectory, "snapshots"),
        json = OurTripsJson.default,
        io = dispatcher,
    )

    val spaceRepository = SpaceRepository(api = api, snapshotCache = snapshotCache)
    val authRepository = AuthRepository(
        api = api,
        sessionStore = sessionStore,
        lastSpaceStore = lastSpaceStore,
    )

    // 媒体加载器走真实实现（内存/磁盘缓存），网络层用空 Mock：夹具内不会真正下载媒体。
    val mediaLoader = AuthenticatedMediaLoader(
        baseDirectory = File(cacheDirectory, "media"),
        client = HttpClient(MockEngine { respondOk("") }),
        io = dispatcher,
    )

    val activeSpaceStore = ActiveSpaceStore(
        spaceRepository = spaceRepository,
        lastSpaceStore = lastSpaceStore,
        appMessages = appMessages,
        mediaLoader = mediaLoader,
        scope = scope.backgroundScope,
    )
    val sessionManager = SessionManager(
        authRepository = authRepository,
        spaceRepository = spaceRepository,
        activeSpaceStore = activeSpaceStore,
        appMessages = appMessages,
        mediaLoader = mediaLoader,
        scope = scope.backgroundScope,
    )

    val messages = mutableListOf<AppMessage>()
    val events = mutableListOf<ActiveSpaceEvent>()
    val sessionEvents = mutableListOf<SessionEvent>()

    init {
        scope.backgroundScope.launch { appMessages.messages.collect { messages += it } }
        scope.backgroundScope.launch { activeSpaceStore.events.collect { events += it } }
        scope.backgroundScope.launch { sessionManager.events.collect { sessionEvents += it } }
    }

    suspend fun lastSpaceSlug(): String? = lastSpaceStore.slug(Fixtures.origin, Fixtures.userId)

    suspend fun saveTokenLocally(token: String) = sessionStore.saveToken(token, Fixtures.origin)
}

/** 在当前测试调度器上创建夹具；配合 `runTest(UnconfinedTestDispatcher())` 使用，协程会立即执行。 */
fun TestScope.stateHarness(cacheDirectory: File): StateTestHarness = StateTestHarness(
    scope = this,
    cacheDirectory = cacheDirectory,
    dispatcher = UnconfinedTestDispatcher(testScheduler),
)
