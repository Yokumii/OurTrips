package cn.yokumi.ourtrips.core.data.repository

import cn.yokumi.ourtrips.core.config.ServerConfig
import cn.yokumi.ourtrips.core.data.cache.SnapshotCache
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.network.ApiClient
import javax.inject.Inject
import javax.inject.Singleton

/** 空间列表与空间快照的数据访问，并负责快照的磁盘缓存。 */
@Singleton
class SpaceRepository @Inject constructor(
    private val api: ApiClient,
    private val snapshotCache: SnapshotCache,
) {
    private val origin: String
        get() = ServerConfig.currentOrigin

    suspend fun fetchSnapshot(slug: String): SpaceSnapshotDTO = api.getSnapshot(slug)

    suspend fun listSpaces(): List<SpaceDTO> = api.listSpaces()

    suspend fun cachedSnapshot(userId: String, slug: String): SpaceSnapshotDTO? =
        snapshotCache.load(origin, userId, slug)

    suspend fun cacheSnapshot(snapshot: SpaceSnapshotDTO, userId: String, slug: String) =
        snapshotCache.save(snapshot, origin, userId, slug)

    suspend fun removeCachedSpace(userId: String, slug: String) =
        snapshotCache.removeSpace(origin, userId, slug)

    suspend fun clearUserCache(userId: String) = snapshotCache.clearUser(origin, userId)
}
