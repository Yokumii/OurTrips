package cn.yokumi.ourtrips.core.model

import kotlinx.serialization.Serializable

@Serializable
data class UserDTO(
    val id: String,
    val email: String,
    val name: String,
    val avatarColor: String,
    val createdAt: String,
)

@Serializable
data class SpaceDTO(
    val id: String,
    val slug: String,
    val name: String,
    val type: SpaceType,
    val description: String,
    val role: SpaceRole,
    val memberCount: Int,
    val hasMapboxToken: Boolean,
    val mapboxToken: String? = null,
    val createdAt: String,
) {
    val isOrganization: Boolean
        get() = type == SpaceType.ORGANIZATION

    val isAdmin: Boolean
        get() = role == SpaceRole.OWNER || role == SpaceRole.ADMIN
}

@Serializable
data class SpaceMemberDTO(
    val userId: String,
    val name: String,
    val email: String,
    val avatarColor: String,
    val role: SpaceRole,
    val joinedAt: String,
)

@Serializable
data class SpaceInviteDTO(
    val id: String,
    val code: String,
    val role: SpaceRole,
    val maxUses: Int? = null,
    val usedCount: Int,
    val expiresAt: String? = null,
    val createdAt: String,
)

@Serializable
data class StationPoint(
    val name: String,
    val latitude: Double,
    val longitude: Double,
)

@Serializable
data class PlaceDTO(
    val id: String,
    val spaceId: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val kind: String,
    val province: String,
    val city: String,
    val district: String,
    val note: String,
    val station: StationPoint? = null,
    val createdBy: String,
    val updatedAt: String,
) {
    val regionText: String
        get() = listOf(province, city, district).filter { it.isNotEmpty() }.joinToString(" · ")
}

@Serializable
data class MediaDTO(
    val id: String,
    val momentId: String? = null,
    val url: String,
    val thumbUrl: String,
    val mimeType: String,
    val width: Int? = null,
    val height: Int? = null,
    val sortOrder: Int,
) {
    val isSvg: Boolean
        get() = mimeType.lowercase().contains("svg")
}

@Serializable
data class CostInfo(
    val kind: CostKind = CostKind.GENERAL,
    val items: List<String> = emptyList(),
    val verdict: CostVerdict? = null,
    val amount: Double? = null,
    val currency: String = "CNY",
    val people: Int? = null,
)

@Serializable
data class MomentDTO(
    val id: String,
    val spaceId: String,
    val tripId: String? = null,
    val placeId: String? = null,
    val authorId: String,
    val authorName: String,
    val authorAvatarColor: String,
    val kind: MomentKind,
    val occurredAt: String,
    val dateKey: String,
    val text: String,
    val cost: CostInfo? = null,
    val media: List<MediaDTO>,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable
data class BillDTO(
    val id: String,
    val spaceId: String,
    val tripId: String? = null,
    val momentId: String? = null,
    val authorId: String,
    val authorName: String,
    val authorAvatarColor: String,
    val occurredAt: String,
    val dateKey: String,
    val kind: BillKind,
    val amount: Double,
    val currency: String,
    val category: String,
    val note: String,
)

@Serializable
data class StraightLeg(
    val from: String,
    val to: String,
    val mode: RouteMode,
)

@Serializable
data class RouteSegment(
    val fromPlaceId: String,
    val toPlaceId: String,
    val mode: RouteMode,
    val straight: Boolean,
    // GeoJSON 坐标顺序：[经度, 纬度]
    val coordinates: List<List<Double>>,
    val distanceKm: Double,
    val durationSec: Double,
)

@Serializable
data class TripDTO(
    val id: String,
    val spaceId: String,
    val slug: String,
    val title: String,
    val startDate: String,
    val endDate: String,
    val description: String,
    val color: String? = null,
    val straightLegs: List<StraightLeg>,
    val waypoints: List<String>,
    val createdBy: String,
    val dayCount: Int,
    val placeIds: List<String>,
    val momentIds: List<String>,
    val photoCount: Int,
    val drivingKm: Double,
    val totalKm: Double,
    val segments: List<RouteSegment>,
) {
    val startYear: Int
        get() = startDate.take(4).toIntOrNull() ?: 0
}

@Serializable
data class SpaceSnapshotDTO(
    val space: SpaceDTO,
    val effectiveMapboxToken: String,
    val members: List<SpaceMemberDTO>,
    val places: List<PlaceDTO>,
    val trips: List<TripDTO>,
    val moments: List<MomentDTO>,
    val bills: List<BillDTO>,
)
