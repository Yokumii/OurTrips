package cn.yokumi.ourtrips.core.geo

import android.content.Context
import cn.yokumi.ourtrips.core.common.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 内置城市边界的加载与查询，对齐 iOS CityRegionsStore：
 * cities.json（370 个中国地级市，约 1800 个多边形）在首次访问时异步解析，进程内复用。
 * 雾效统计的输入是"每个地点的坐标 + 时刻数权重"。
 */
@Singleton
class CityRegionsStore private constructor(
    private val io: CoroutineDispatcher,
    private val readJson: () -> String?,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        @IoDispatcher io: CoroutineDispatcher,
    ) : this(
        io = io,
        readJson = {
            context.assets.open("cities.json").use { stream ->
                stream.readBytes().decodeToString()
            }
        },
    )

    private val loadMutex = Mutex()

    @Volatile
    private var cache: List<CityBoundary>? = null

    /** 已解析的城市边界；首次调用会切换到注入的 IO 调度器解析，并发首调只解析一次。 */
    suspend fun cities(): List<CityBoundary> {
        cache?.let { return it }
        return loadMutex.withLock {
            cache ?: withContext(io) { load() }.also { cache = it }
        }
    }

    private fun load(): List<CityBoundary> = runCatching {
        val json = readJson() ?: return emptyList()
        CityRegionParser.parse(json)
    }.getOrDefault(emptyList())

    internal companion object {
        internal fun forTesting(
            io: CoroutineDispatcher,
            readJson: () -> String?,
        ): CityRegionsStore = CityRegionsStore(io = io, readJson = readJson)
    }
}
