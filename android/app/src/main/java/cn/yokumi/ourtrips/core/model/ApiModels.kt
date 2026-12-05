package cn.yokumi.ourtrips.core.model

import kotlinx.serialization.Serializable

// 与后端 API 交互用的请求体和响应体定义。

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class RegisterRequest(val email: String, val name: String, val password: String, val inviteCode: String? = null)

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
data class AcceptInviteResponse(val spaceSlug: String, val spaces: List<SpaceDTO> = emptyList())

@Serializable
data class SpacesListResponse(val spaces: List<SpaceDTO> = emptyList())

@Serializable
data class CreateSpaceRequest(val name: String, val description: String)

@Serializable
data class CreateSpaceResponse(val space: SpaceDTO, val spaces: List<SpaceDTO> = emptyList())

/** 更新空间设置的补丁载荷；[clearMapboxToken] 为 true 时显式发送 `mapboxToken: null` 清空自定义令牌。 */
data class UpdateSpaceRequest(
    val name: String? = null,
    val description: String? = null,
    val mapboxToken: String? = null,
    val clearMapboxToken: Boolean = false,
)

@Serializable
data class InvitesListResponse(val invites: List<SpaceInviteDTO> = emptyList())

@Serializable
data class CreateInviteRequest(val role: String, val maxUses: Int? = null, val expiresInDays: Int? = null)

@Serializable
data class CreateInviteResponse(val invite: SpaceInviteDTO)

@Serializable
data class SeedDemoResponse(
    val ok: Boolean = true,
    val placesCount: Int = 0,
    val tripsCount: Int = 0,
    val momentsCount: Int = 0,
)

@Serializable
data class CreateBillRequest(
    val tripId: String? = null,
    val momentId: String? = null,
    val occurredAt: String,
    val kind: BillKind,
    val amount: Double,
    val currency: String,
    val category: String,
    val note: String,
)

@Serializable
data class CreateIdResponse(val id: String)

@Serializable
data class OkResponse(val ok: Boolean)

@Serializable
internal data class ApiErrorBody(val error: String)
