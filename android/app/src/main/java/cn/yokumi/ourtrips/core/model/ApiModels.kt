package cn.yokumi.ourtrips.core.model

import kotlinx.serialization.Serializable

// 与后端 API 交互用的请求体和响应体定义。

@Serializable
data class LoginRequest(
    val email: String,
    val password: String,
)

@Serializable
data class RegisterRequest(
    val email: String,
    val name: String,
    val password: String,
    val inviteCode: String? = null,
)

@Serializable
data class AuthMeResponse(
    val user: UserDTO? = null,
    val spaces: List<SpaceDTO> = emptyList(),
    val allowRegistration: Boolean = true,
    val hasUsers: Boolean = true,
    val hasGlobalMapboxToken: Boolean = false,
)

@Serializable
data class AuthSessionResponse(
    val user: UserDTO,
    val spaces: List<SpaceDTO> = emptyList(),
    val defaultSpaceSlug: String? = null,
    val token: String? = null,
    val expiresAt: String? = null,
)

@Serializable
data class InvitePreviewDTO(
    val code: String,
    val role: SpaceRole,
    val spaceName: String,
    val spaceSlug: String,
    val spaceDescription: String,
)

@Serializable
data class AcceptInviteResponse(
    val spaceSlug: String,
    val spaces: List<SpaceDTO> = emptyList(),
)

@Serializable
data class SpacesListResponse(
    val spaces: List<SpaceDTO> = emptyList(),
)

@Serializable
data class OkResponse(
    val ok: Boolean,
)

@Serializable
internal data class ApiErrorBody(
    val error: String,
)
