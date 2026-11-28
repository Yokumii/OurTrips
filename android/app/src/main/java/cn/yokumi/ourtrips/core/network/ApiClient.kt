package cn.yokumi.ourtrips.core.network

import cn.yokumi.ourtrips.core.model.AcceptInviteResponse
import cn.yokumi.ourtrips.core.model.AuthMeResponse
import cn.yokumi.ourtrips.core.model.AuthSessionResponse
import cn.yokumi.ourtrips.core.model.InvitePreviewDTO
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO

/** OurTrips 后端 API。本步只包含会话与空间加载需要的接口，其余接口随功能迁移逐步补充。 */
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

    suspend fun getSnapshot(slug: String): SpaceSnapshotDTO
}
