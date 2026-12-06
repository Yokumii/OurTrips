package cn.yokumi.ourtrips.core.network

import cn.yokumi.ourtrips.core.model.AcceptInviteResponse
import cn.yokumi.ourtrips.core.model.AuthMeResponse
import cn.yokumi.ourtrips.core.model.AuthSessionResponse
import cn.yokumi.ourtrips.core.model.CreateBillRequest
import cn.yokumi.ourtrips.core.model.CreateMomentRequest
import cn.yokumi.ourtrips.core.model.CreatePlaceRequest
import cn.yokumi.ourtrips.core.model.CreateSpaceResponse
import cn.yokumi.ourtrips.core.model.CreateTripRequest
import cn.yokumi.ourtrips.core.model.CreateTripResponse
import cn.yokumi.ourtrips.core.model.InvitePreviewDTO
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

/** OurTrips 后端 API（认证、空间快照与空间协作写接口）。 */
interface ApiClient {
    /** 更新当前会话令牌；传 null 表示未登录。 */
    fun setToken(token: String?)

    /**
     * 请求带着"当前仍然有效"的令牌却收到 401 时回调，用于全局登出。
     * 如果令牌在请求期间已被替换（例如重新登录），则不会回调，避免迟到的响应踢掉新会话。
     */
    fun setUnauthorizedHandler(handler: (suspend () -> Unit)?)

    suspend fun me(): AuthMeResponse

    suspend fun login(email: String, password: String): AuthSessionResponse

    suspend fun register(email: String, name: String, password: String, inviteCode: String?): AuthSessionResponse

    /** 尽力通知后端吊销会话，失败时忽略。 */
    suspend fun logout()

    suspend fun previewInvite(code: String): InvitePreviewDTO

    suspend fun acceptInvite(code: String): AcceptInviteResponse

    suspend fun listSpaces(): List<SpaceDTO>

    suspend fun createSpace(name: String, description: String): CreateSpaceResponse

    suspend fun getSnapshot(slug: String): SpaceSnapshotDTO

    suspend fun updateSpace(slug: String, payload: UpdateSpaceRequest): List<SpaceDTO>

    suspend fun listInvites(slug: String): List<SpaceInviteDTO>

    suspend fun createInvite(slug: String, role: String, maxUses: Int?, expiresInDays: Int?): SpaceInviteDTO

    suspend fun deleteInvite(slug: String, inviteId: String)

    suspend fun removeMember(slug: String, userId: String)

    suspend fun seedDemo(slug: String): SeedDemoResponse

    suspend fun createBill(slug: String, payload: CreateBillRequest): String

    suspend fun deleteBill(slug: String, billId: String)

    suspend fun createPlace(slug: String, payload: CreatePlaceRequest): PlaceDTO

    suspend fun deletePlace(slug: String, placeId: String)

    suspend fun createMoment(slug: String, payload: CreateMomentRequest): String

    suspend fun updateMoment(slug: String, momentId: String, payload: UpdateMomentRequest)

    suspend fun deleteMoment(slug: String, momentId: String)

    suspend fun uploadMedia(
        slug: String,
        mainBytes: ByteArray,
        thumbBytes: ByteArray?,
        width: Int,
        height: Int,
        mainMimeType: String = "image/jpeg",
        thumbMimeType: String = "image/webp",
    ): MediaDTO

    /** 尽力清理未绑定到时刻的临时上传媒体，失败时忽略。 */
    suspend fun deleteUnboundMedia(slug: String, mediaId: String)

    suspend fun createTrip(slug: String, payload: CreateTripRequest): CreateTripResponse

    suspend fun updateTrip(slug: String, tripId: String, payload: UpdateTripRequest)

    suspend fun deleteTrip(slug: String, tripId: String)

    suspend fun syncRoutes(slug: String): RouteSyncResponse
}
