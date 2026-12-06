package cn.yokumi.ourtrips.core.network

import cn.yokumi.ourtrips.core.config.ServerConfig
import cn.yokumi.ourtrips.core.model.AcceptInviteResponse
import cn.yokumi.ourtrips.core.model.ApiErrorBody
import cn.yokumi.ourtrips.core.model.AuthMeResponse
import cn.yokumi.ourtrips.core.model.AuthSessionResponse
import cn.yokumi.ourtrips.core.model.CreateBillRequest
import cn.yokumi.ourtrips.core.model.CreateIdResponse
import cn.yokumi.ourtrips.core.model.CreateInviteRequest
import cn.yokumi.ourtrips.core.model.CreateInviteResponse
import cn.yokumi.ourtrips.core.model.CreateMomentRequest
import cn.yokumi.ourtrips.core.model.CreatePlaceRequest
import cn.yokumi.ourtrips.core.model.CreatePlaceResponse
import cn.yokumi.ourtrips.core.model.CreateSpaceRequest
import cn.yokumi.ourtrips.core.model.CreateSpaceResponse
import cn.yokumi.ourtrips.core.model.CreateTripRequest
import cn.yokumi.ourtrips.core.model.CreateTripResponse
import cn.yokumi.ourtrips.core.model.InvitePreviewDTO
import cn.yokumi.ourtrips.core.model.InvitesListResponse
import cn.yokumi.ourtrips.core.model.LoginRequest
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.OkResponse
import cn.yokumi.ourtrips.core.model.PatchField
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.RegisterRequest
import cn.yokumi.ourtrips.core.model.RouteSyncResponse
import cn.yokumi.ourtrips.core.model.SeedDemoResponse
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceInviteDTO
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.SpacesListResponse
import cn.yokumi.ourtrips.core.model.UpdateMomentRequest
import cn.yokumi.ourtrips.core.model.UpdateSpaceRequest
import cn.yokumi.ourtrips.core.model.UpdateTripRequest
import cn.yokumi.ourtrips.core.model.UploadMediaResponse
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

/** 基于 Ktor 的 [ApiClient] 实现。 */
class KtorApiClient @Inject constructor(private val client: HttpClient, private val json: Json) : ApiClient {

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

    override suspend fun me(): AuthMeResponse = request(HttpMethod.Get, "/api/auth/me", notifyUnauthorized = false)

    override suspend fun login(email: String, password: String): AuthSessionResponse = request(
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

    override suspend fun createSpace(name: String, description: String): CreateSpaceResponse = request(
        method = HttpMethod.Post,
        path = "/api/spaces",
        body = json.encodeToString(CreateSpaceRequest(name = name, description = description)),
    )

    override suspend fun getSnapshot(slug: String): SpaceSnapshotDTO =
        request(HttpMethod.Get, "/api/spaces/${encodePathSegment(slug)}/snapshot")

    override suspend fun updateSpace(slug: String, payload: UpdateSpaceRequest): List<SpaceDTO> {
        val patchBody = buildJsonObject {
            payload.name?.let { put("name", it) }
            payload.description?.let { put("description", it) }
            when {
                payload.clearMapboxToken -> put("mapboxToken", JsonNull)
                payload.mapboxToken != null -> put("mapboxToken", payload.mapboxToken)
            }
        }
        return request<SpacesListResponse>(
            method = HttpMethod.Patch,
            path = "/api/spaces/${encodePathSegment(slug)}",
            body = patchBody.toString(),
        ).spaces
    }

    override suspend fun listInvites(slug: String): List<SpaceInviteDTO> =
        request<InvitesListResponse>(HttpMethod.Get, "/api/spaces/${encodePathSegment(slug)}/invites").invites

    override suspend fun createInvite(slug: String, role: String, maxUses: Int?, expiresInDays: Int?): SpaceInviteDTO =
        request<CreateInviteResponse>(
            method = HttpMethod.Post,
            path = "/api/spaces/${encodePathSegment(slug)}/invites",
            body = json.encodeToString(
                CreateInviteRequest(role = role, maxUses = maxUses, expiresInDays = expiresInDays),
            ),
        ).invite

    override suspend fun deleteInvite(slug: String, inviteId: String) {
        request<OkResponse>(
            method = HttpMethod.Delete,
            path = "/api/spaces/${encodePathSegment(slug)}/invites/${encodePathSegment(inviteId)}",
        )
    }

    override suspend fun removeMember(slug: String, userId: String) {
        request<OkResponse>(
            method = HttpMethod.Delete,
            path = "/api/spaces/${encodePathSegment(slug)}/members/${encodePathSegment(userId)}",
        )
    }

    override suspend fun seedDemo(slug: String): SeedDemoResponse = request(
        method = HttpMethod.Post,
        path = "/api/spaces/${encodePathSegment(slug)}/seed-demo",
    )

    override suspend fun createBill(slug: String, payload: CreateBillRequest): String = request<CreateIdResponse>(
        method = HttpMethod.Post,
        path = "/api/spaces/${encodePathSegment(slug)}/bills",
        body = json.encodeToString(payload),
    ).id

    override suspend fun deleteBill(slug: String, billId: String) {
        request<OkResponse>(
            method = HttpMethod.Delete,
            path = "/api/spaces/${encodePathSegment(slug)}/bills/${encodePathSegment(billId)}",
        )
    }

    override suspend fun createPlace(slug: String, payload: CreatePlaceRequest): PlaceDTO =
        request<CreatePlaceResponse>(
            method = HttpMethod.Post,
            path = "/api/spaces/${encodePathSegment(slug)}/places",
            body = json.encodeToString(payload),
        ).place

    override suspend fun deletePlace(slug: String, placeId: String) {
        request<OkResponse>(
            method = HttpMethod.Delete,
            path = "/api/spaces/${encodePathSegment(slug)}/places/${encodePathSegment(placeId)}",
        )
    }

    override suspend fun createMoment(slug: String, payload: CreateMomentRequest): String = request<CreateIdResponse>(
        method = HttpMethod.Post,
        path = "/api/spaces/${encodePathSegment(slug)}/moments",
        body = json.encodeToString(payload),
    ).id

    override suspend fun updateMoment(slug: String, momentId: String, payload: UpdateMomentRequest) {
        val patchBody = buildJsonObject {
            putPatch("tripId", payload.tripId)
            putPatch("placeId", payload.placeId)
            putPatch("kind", payload.kind)
            putPatch("occurredAt", payload.occurredAt)
            putPatch("text", payload.text)
            putPatch("cost", payload.cost)
            putPatch("mediaIds", payload.mediaIds)
        }
        request<OkResponse>(
            method = HttpMethod.Patch,
            path = "/api/spaces/${encodePathSegment(slug)}/moments/${encodePathSegment(momentId)}",
            body = patchBody.toString(),
        )
    }

    override suspend fun deleteMoment(slug: String, momentId: String) {
        request<OkResponse>(
            method = HttpMethod.Delete,
            path = "/api/spaces/${encodePathSegment(slug)}/moments/${encodePathSegment(momentId)}",
        )
    }

    override suspend fun uploadMedia(
        slug: String,
        mainJpeg: ByteArray,
        thumbJpeg: ByteArray?,
        width: Int,
        height: Int,
    ): MediaDTO {
        val multipart = MultiPartFormDataContent(
            formData {
                append(
                    key = "file",
                    value = mainJpeg,
                    headers = Headers.build {
                        append(HttpHeaders.ContentType, ContentType.Image.JPEG.toString())
                        append(HttpHeaders.ContentDisposition, "filename=\"photo.jpg\"")
                    },
                )
                if (thumbJpeg != null) {
                    append(
                        key = "thumb",
                        value = thumbJpeg,
                        headers = Headers.build {
                            append(HttpHeaders.ContentType, ContentType.Image.JPEG.toString())
                            append(HttpHeaders.ContentDisposition, "filename=\"thumb.jpg\"")
                        },
                    )
                }
                append("width", width.toString())
                append("height", height.toString())
            },
        )
        return executeMultipart<UploadMediaResponse>(
            path = "/api/spaces/${encodePathSegment(slug)}/media",
            content = multipart,
        ).media
    }

    override suspend fun deleteUnboundMedia(slug: String, mediaId: String) {
        try {
            request<OkResponse>(
                method = HttpMethod.Delete,
                path = "/api/spaces/${encodePathSegment(slug)}/media/${encodePathSegment(mediaId)}",
                notifyUnauthorized = false,
            )
        } catch (_: ApiError) {
            // 临时上传媒体的清理属于尽力而为，失败不阻断界面流转。
        }
    }

    override suspend fun createTrip(slug: String, payload: CreateTripRequest): CreateTripResponse = request(
        method = HttpMethod.Post,
        path = "/api/spaces/${encodePathSegment(slug)}/trips",
        body = json.encodeToString(payload),
    )

    override suspend fun updateTrip(slug: String, tripId: String, payload: UpdateTripRequest) {
        val patchBody = buildJsonObject {
            putPatch("title", payload.title)
            putPatch("startDate", payload.startDate)
            putPatch("endDate", payload.endDate)
            putPatch("description", payload.description)
            putPatch("color", payload.color)
            putPatch("straightLegs", payload.straightLegs)
            putPatch("waypoints", payload.waypoints)
        }
        request<OkResponse>(
            method = HttpMethod.Patch,
            path = "/api/spaces/${encodePathSegment(slug)}/trips/${encodePathSegment(tripId)}",
            body = patchBody.toString(),
        )
    }

    override suspend fun deleteTrip(slug: String, tripId: String) {
        request<OkResponse>(
            method = HttpMethod.Delete,
            path = "/api/spaces/${encodePathSegment(slug)}/trips/${encodePathSegment(tripId)}",
        )
    }

    override suspend fun syncRoutes(slug: String): RouteSyncResponse = request(
        method = HttpMethod.Post,
        path = "/api/spaces/${encodePathSegment(slug)}/routes/sync",
    )

    private inline fun <reified V> JsonObjectBuilder.putPatch(key: String, field: PatchField<V>) {
        when (field) {
            PatchField.Unchanged -> Unit
            PatchField.Clear -> put(key, JsonNull)
            is PatchField.Value -> put(key, json.encodeToJsonElement(field.value))
        }
    }

    private suspend inline fun <reified T> executeMultipart(path: String, content: MultiPartFormDataContent): T {
        val builder = HttpRequestBuilder()
        builder.method = HttpMethod.Post
        builder.url("${ServerConfig.currentOrigin}$path")
        builder.headers.append(HttpHeaders.Accept, ContentType.Application.Json.toString())
        val tokenUsed = bearerToken
        if (tokenUsed != null) {
            builder.headers.append(HttpHeaders.Authorization, "Bearer $tokenUsed")
        }
        builder.setBody(content)

        val response = try {
            client.request(builder)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw ApiError.Network(error.message ?: error::class.java.simpleName)
        }

        val text = response.bodyAsText()
        if (!response.status.isSuccess()) {
            if (
                response.status == HttpStatusCode.Unauthorized &&
                tokenUsed != null &&
                tokenUsed == bearerToken
            ) {
                unauthorizedHandler?.invoke()
            }
            val serverMessage = try {
                json.decodeFromString<ApiErrorBody>(text).error
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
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
