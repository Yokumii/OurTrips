package cn.yokumi.ourtrips.core.geo

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 内置城市边界的加载与查询，对齐 iOS CityRegionsStore：
 * cities.json（370 个中国地级市，约 1800 个多边形）在首次访问时异步解析，进程内复用。
 * 雾效统计的输入是"每个地点的坐标 + 时刻数权重"。
 */
@Singleton
class CityRegionsStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    @Volatile
    private var cache: List<CityBoundary>? = null

    /** 已解析的城市边界；首次调用会切换到 IO 线程解析。 */
    suspend fun cities(): List<CityBoundary> {
        cache?.let { return it }
        return withContext(Dispatchers.IO) {
            cache ?: load().also { cache = it }
        }
    }

    private fun load(): List<CityBoundary> = runCatching {
        context.assets.open("cities.json").use { stream ->
            CityRegionParser.parse(stream.readBytes().decodeToString())
        }
    }.getOrDefault(emptyList())
}
