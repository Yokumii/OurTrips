package cn.yokumi.ourtrips.core.data.repository

import cn.yokumi.ourtrips.core.config.ServerConfig
import cn.yokumi.ourtrips.core.data.cache.SnapshotCache
import cn.yokumi.ourtrips.core.model.CreateBillRequest
import cn.yokumi.ourtrips.core.model.CreateMomentRequest
import cn.yokumi.ourtrips.core.model.CreatePlaceRequest
import cn.yokumi.ourtrips.core.model.CreateSpaceResponse
import cn.yokumi.ourtrips.core.model.CreateTripRequest
import cn.yokumi.ourtrips.core.model.CreateTripResponse
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.RouteSyncResponse
import cn.yokumi.ourtrips.core.model.SeedDemoResponse
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceInviteDTO
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.UpdateMomentRequest
import cn.yokumi.ourtrips.core.model.UpdateSpaceRequest
import cn.yokumi.ourtrips.core.model.UpdateTripRequest
import cn.yokumi.ourtrips.core.network.ApiClient
import javax.inject.Inject
import javax.inject.Singleton

/** 空间列表、空间快照、成员邀请与演示数据访问，并负责快照的磁盘缓存。 */
@Singleton
class SpaceRepository @Inject constructor(private val api: ApiClient, private val snapshotCache: SnapshotCache) {
    private val origin: String
        get() = ServerConfig.currentOrigin

    suspend fun fetchSnapshot(slug: String): SpaceSnapshotDTO = api.getSnapshot(slug)

    suspend fun listSpaces(): List<SpaceDTO> = api.listSpaces()

    suspend fun createSpace(name: String, description: String): CreateSpaceResponse = api.createSpace(name, description)

    suspend fun updateSpace(slug: String, payload: UpdateSpaceRequest): List<SpaceDTO> = api.updateSpace(slug, payload)

    suspend fun listInvites(slug: String): List<SpaceInviteDTO> = api.listInvites(slug)

    suspend fun createInvite(slug: String, role: String, maxUses: Int?, expiresInDays: Int?): SpaceInviteDTO =
        api.createInvite(slug = slug, role = role, maxUses = maxUses, expiresInDays = expiresInDays)

    suspend fun deleteInvite(slug: String, inviteId: String) = api.deleteInvite(slug = slug, inviteId = inviteId)

    suspend fun removeMember(slug: String, userId: String) = api.removeMember(slug = slug, userId = userId)

    suspend fun seedDemo(slug: String): SeedDemoResponse = api.seedDemo(slug)

    suspend fun createBill(slug: String, payload: CreateBillRequest): String = api.createBill(slug, payload)

    suspend fun deleteBill(slug: String, billId: String) = api.deleteBill(slug = slug, billId = billId)

    suspend fun createPlace(slug: String, payload: CreatePlaceRequest): PlaceDTO = api.createPlace(slug, payload)

    suspend fun deletePlace(slug: String, placeId: String) = api.deletePlace(slug = slug, placeId = placeId)

    suspend fun createMoment(slug: String, payload: CreateMomentRequest): String = api.createMoment(slug, payload)

    suspend fun updateMoment(slug: String, momentId: String, payload: UpdateMomentRequest) =
        api.updateMoment(slug = slug, momentId = momentId, payload = payload)

    suspend fun deleteMoment(slug: String, momentId: String) = api.deleteMoment(slug = slug, momentId = momentId)

    suspend fun uploadMedia(
        slug: String,
        mainBytes: ByteArray,
        thumbBytes: ByteArray?,
        width: Int,
        height: Int,
        mainMimeType: String = "image/jpeg",
        thumbMimeType: String = "image/webp",
    ): MediaDTO = api.uploadMedia(
        slug = slug,
        mainBytes = mainBytes,
        thumbBytes = thumbBytes,
        width = width,
        height = height,
        mainMimeType = mainMimeType,
        thumbMimeType = thumbMimeType,
    )

    suspend fun deleteUnboundMedia(slug: String, mediaId: String) =
        api.deleteUnboundMedia(slug = slug, mediaId = mediaId)

    suspend fun createTrip(slug: String, payload: CreateTripRequest): CreateTripResponse =
        api.createTrip(slug = slug, payload = payload)

    suspend fun updateTrip(slug: String, tripId: String, payload: UpdateTripRequest) =
        api.updateTrip(slug = slug, tripId = tripId, payload = payload)

    suspend fun deleteTrip(slug: String, tripId: String) = api.deleteTrip(slug = slug, tripId = tripId)

    suspend fun syncRoutes(slug: String): RouteSyncResponse = api.syncRoutes(slug)

    suspend fun cachedSnapshot(userId: String, slug: String): SpaceSnapshotDTO? =
        snapshotCache.load(origin, userId, slug)

    suspend fun cacheSnapshot(snapshot: SpaceSnapshotDTO, userId: String, slug: String) =
        snapshotCache.save(snapshot, origin, userId, slug)

    suspend fun removeCachedSpace(userId: String, slug: String) = snapshotCache.removeSpace(origin, userId, slug)

    suspend fun clearUserCache(userId: String) = snapshotCache.clearUser(origin, userId)
}
