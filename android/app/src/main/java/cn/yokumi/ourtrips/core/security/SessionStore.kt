package cn.yokumi.ourtrips.core.security

/** 按 origin 隔离的会话令牌存储。 */
interface SessionStore {
    suspend fun loadToken(origin: String): String?

    suspend fun saveToken(token: String, origin: String)

    suspend fun clearToken(origin: String)
}
