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
data class CreatePlaceRequest(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val kind: String,
    val province: String = "",
    val city: String = "",
    val district: String = "",
    val note: String = "",
)

@Serializable
data class CreatePlaceResponse(val place: PlaceDTO)

@Serializable
data class CreateMomentRequest(
    val tripId: String? = null,
    val placeId: String? = null,
    val kind: MomentKind,
    val occurredAt: String,
    val text: String,
    val cost: CostInfo? = null,
    val mediaIds: List<String> = emptyList(),
)

/** 更新时刻的 PATCH 载荷，支持显式清空 `tripId`、`placeId` 或 `cost`。 */
data class UpdateMomentRequest(
    val tripId: PatchField<String> = PatchField.Unchanged,
    val placeId: PatchField<String> = PatchField.Unchanged,
    val kind: PatchField<MomentKind> = PatchField.Unchanged,
    val occurredAt: PatchField<String> = PatchField.Unchanged,
    val text: PatchField<String> = PatchField.Unchanged,
    val cost: PatchField<CostInfo> = PatchField.Unchanged,
    val mediaIds: PatchField<List<String>> = PatchField.Unchanged,
)

@Serializable
data class UploadMediaResponse(val media: MediaDTO)

@Serializable
data class CreateTripRequest(
    val title: String,
    val startDate: String,
    val endDate: String,
    val description: String,
    val color: String? = null,
    val straightLegs: List<StraightLeg> = emptyList(),
    val waypoints: List<String> = emptyList(),
)

@Serializable
data class CreateTripResponse(val id: String, val slug: String)

/** 更新旅程的 PATCH 载荷，支持三态字段局部更新。 */
data class UpdateTripRequest(
    val title: PatchField<String> = PatchField.Unchanged,
    val startDate: PatchField<String> = PatchField.Unchanged,
    val endDate: PatchField<String> = PatchField.Unchanged,
    val description: PatchField<String> = PatchField.Unchanged,
    val color: PatchField<String> = PatchField.Unchanged,
    val straightLegs: PatchField<List<StraightLeg>> = PatchField.Unchanged,
    val waypoints: PatchField<List<String>> = PatchField.Unchanged,
)

@Serializable
data class RouteSyncResponse(val fetched: Int = 0, val failed: Int = 0)

@Serializable
data class CreateIdResponse(val id: String)

@Serializable
data class OkResponse(val ok: Boolean)

@Serializable
internal data class ApiErrorBody(val error: String)
