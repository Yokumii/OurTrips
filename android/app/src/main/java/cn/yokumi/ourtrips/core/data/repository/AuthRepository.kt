package cn.yokumi.ourtrips.core.data.repository

import cn.yokumi.ourtrips.core.config.ServerConfig
import cn.yokumi.ourtrips.core.data.preferences.LastSpaceStore
import cn.yokumi.ourtrips.core.model.AcceptInviteResponse
import cn.yokumi.ourtrips.core.model.AuthMeResponse
import cn.yokumi.ourtrips.core.model.AuthSessionResponse
import cn.yokumi.ourtrips.core.model.InvitePreviewDTO
import cn.yokumi.ourtrips.core.network.ApiClient
import cn.yokumi.ourtrips.core.security.SessionStore
import javax.inject.Inject
import javax.inject.Singleton

/** 账号、会话令牌与邀请相关的数据访问。 */
@Singleton
class AuthRepository @Inject constructor(
    private val api: ApiClient,
    private val sessionStore: SessionStore,
    private val lastSpaceStore: LastSpaceStore,
) {
    private val origin: String
        get() = ServerConfig.currentOrigin

    fun setApiToken(token: String?) {
        api.setToken(token)
    }

    fun setUnauthorizedHandler(handler: (suspend () -> Unit)?) {
        api.setUnauthorizedHandler(handler)
    }

    suspend fun loadSessionToken(): String? = sessionStore.loadToken(origin)

    suspend fun saveSessionToken(token: String) = sessionStore.saveToken(token, origin)

    suspend fun clearSessionToken() = sessionStore.clearToken(origin)

    suspend fun lastSpaceSlug(userId: String): String? = lastSpaceStore.slug(origin, userId)

    suspend fun setLastSpaceSlug(userId: String, slug: String) = lastSpaceStore.set(origin, userId, slug)

    suspend fun me(): AuthMeResponse = api.me()

    suspend fun login(email: String, password: String): AuthSessionResponse = api.login(email, password)

    suspend fun register(
        email: String,
        name: String,
        password: String,
        inviteCode: String?,
    ): AuthSessionResponse = api.register(email, name, password, inviteCode)

    suspend fun logout() = api.logout()

    suspend fun previewInvite(code: String): InvitePreviewDTO = api.previewInvite(code)

    suspend fun acceptInvite(code: String): AcceptInviteResponse = api.acceptInvite(code)
}
