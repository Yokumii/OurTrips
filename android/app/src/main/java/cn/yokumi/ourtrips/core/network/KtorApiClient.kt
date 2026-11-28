package cn.yokumi.ourtrips.core.network

import cn.yokumi.ourtrips.core.config.ServerConfig
import cn.yokumi.ourtrips.core.model.AcceptInviteResponse
import cn.yokumi.ourtrips.core.model.ApiErrorBody
import cn.yokumi.ourtrips.core.model.AuthMeResponse
import cn.yokumi.ourtrips.core.model.AuthSessionResponse
import cn.yokumi.ourtrips.core.model.InvitePreviewDTO
import cn.yokumi.ourtrips.core.model.LoginRequest
import cn.yokumi.ourtrips.core.model.OkResponse
import cn.yokumi.ourtrips.core.model.RegisterRequest
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.SpacesListResponse
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import javax.inject.Inject

/** 基于 Ktor 的 [ApiClient] 实现。 */
class KtorApiClient @Inject constructor(
    private val client: HttpClient,
    private val json: Json,
) : ApiClient {

    @Volatile
    private var bearerToken: String? = null

    @Volatile
    private var unauthorizedHandler: (suspend () -> Unit)? = null

    override fun setToken(token: String?) {
        bearerToken = token?.takeIf { it.isNotEmpty() }
    }

    override fun setUnauthorizedHandler(handler: (suspend () -> Unit)?) {
        unauthorizedHandler = handler
    }

    override suspend fun me(): AuthMeResponse =
        request(HttpMethod.Get, "/api/auth/me", notifyUnauthorized = false)

    override suspend fun login(email: String, password: String): AuthSessionResponse =
        request(
            method = HttpMethod.Post,
            path = "/api/auth/login",
            body = json.encodeToString(LoginRequest(email, password)),
            extraHeaders = mapOf("X-Auth-Mode" to "bearer"),
            notifyUnauthorized = false,
        )

    override suspend fun register(
        email: String,
        name: String,
        password: String,
        inviteCode: String?,
    ): AuthSessionResponse = request(
        method = HttpMethod.Post,
        path = "/api/auth/register",
        body = json.encodeToString(RegisterRequest(email, name, password, inviteCode)),
        extraHeaders = mapOf("X-Auth-Mode" to "bearer"),
        notifyUnauthorized = false,
    )

    override suspend fun logout() {
        try {
            request<OkResponse>(HttpMethod.Post, "/api/auth/logout", notifyUnauthorized = false)
        } catch (error: ApiError) {
            // 退出登录时后端是否收到通知不影响本地清理。
        }
    }

    override suspend fun previewInvite(code: String): InvitePreviewDTO = request(
        method = HttpMethod.Get,
        path = "/api/auth/invites/${encodePathSegment(normalizeInviteCode(code))}",
        notifyUnauthorized = false,
    )

    override suspend fun acceptInvite(code: String): AcceptInviteResponse =
        request(HttpMethod.Post, "/api/auth/invites/${encodePathSegment(normalizeInviteCode(code))}/accept")

    override suspend fun listSpaces(): List<SpaceDTO> =
        request<SpacesListResponse>(HttpMethod.Get, "/api/spaces").spaces

    override suspend fun getSnapshot(slug: String): SpaceSnapshotDTO =
        request(HttpMethod.Get, "/api/spaces/${encodePathSegment(slug)}/snapshot")

    private suspend inline fun <reified T> request(
        method: HttpMethod,
        path: String,
        body: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        notifyUnauthorized: Boolean = true,
    ): T {
        val builder = HttpRequestBuilder()
        builder.method = method
        builder.url("${ServerConfig.currentOrigin}$path")
        builder.headers.append(HttpHeaders.Accept, ContentType.Application.Json.toString())
        val tokenUsed = bearerToken
        if (tokenUsed != null) {
            builder.headers.append(HttpHeaders.Authorization, "Bearer $tokenUsed")
        }
        for ((name, value) in extraHeaders) {
            builder.headers.append(name, value)
        }
        if (body != null) {
            builder.contentType(ContentType.Application.Json)
            builder.setBody(body)
        }

        val response = try {
            client.request(builder)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw ApiError.Network(error.message ?: error::class.java.simpleName)
        }

        val text = response.bodyAsText()
        if (!response.status.isSuccess()) {
            // 只在"发出去的令牌仍是当前令牌"时才视为会话失效。
            if (
                response.status == HttpStatusCode.Unauthorized &&
                notifyUnauthorized &&
                tokenUsed != null &&
                tokenUsed == bearerToken
            ) {
                unauthorizedHandler?.invoke()
            }
            val serverMessage = try {
                json.decodeFromString<ApiErrorBody>(text).error
            } catch (error: SerializationException) {
                null
            } catch (error: IllegalArgumentException) {
                null
            }
            throw ApiError.Http(response.status.value, serverMessage)
        }

        return try {
            json.decodeFromString<T>(text)
        } catch (error: SerializationException) {
            throw ApiError.Decoding(error.message ?: error::class.java.simpleName)
        }
    }
}

// 邀请码不区分大小写，发送前统一成大写。
private fun normalizeInviteCode(code: String): String = code.trim().uppercase()

// 路径段只保留 URL 的非保留字符，其余一律做百分号编码（与 iOS 端 encodePathSegment 的效果一致）。
internal fun encodePathSegment(raw: String): String {
    val hexDigits = "0123456789ABCDEF"
    val out = StringBuilder(raw.length)
    for (byte in raw.encodeToByteArray()) {
        val code = byte.toInt() and 0xFF
        val char = code.toChar()
        val isUnreserved = code < 0x80 && (
            char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' ||
                char == '-' || char == '.' || char == '_' || char == '~'
            )
        if (isUnreserved) {
            out.append(code.toChar())
        } else {
            out.append('%').append(hexDigits[code ushr 4]).append(hexDigits[code and 0x0F])
        }
    }
    return out.toString()
}
