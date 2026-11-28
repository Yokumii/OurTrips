package cn.yokumi.ourtrips.feature.root

import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceRole
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.SpaceType
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.model.UserDTO

/** 预览用的样例快照；主外壳与各 Tab 外壳的 @Preview 共用，与单元测试夹具互不影响。 */
internal object PreviewSamples {
    fun user(id: String = "usr_demo"): UserDTO = UserDTO(
        id = id,
        email = "demo@example.com",
        name = "示例用户",
        avatarColor = "#3b82f6",
        createdAt = "2026-01-01T00:00:00.000Z",
    )

    fun space(
        slug: String = "demo-trip",
        name: String = "示例空间",
        type: SpaceType = SpaceType.PERSONAL,
        memberCount: Int = 1,
    ): SpaceDTO = SpaceDTO(
        id = "spc_demo",
        slug = slug,
        name = name,
        type = type,
        description = "",
        role = SpaceRole.OWNER,
        memberCount = memberCount,
        hasMapboxToken = false,
        mapboxToken = null,
        createdAt = "2026-01-01T00:00:00.000Z",
    )

    fun snapshot(
        slug: String = "demo-trip",
        spaceName: String = "示例空间",
        placeCount: Int = 12,
        tripCount: Int = 3,
        momentCount: Int = 26,
    ): SpaceSnapshotDTO = SpaceSnapshotDTO(
        space = space(slug, spaceName),
        effectiveMapboxToken = "",
        members = emptyList(),
        places = List(placeCount) { place(it) },
        trips = List(tripCount) { trip(it) },
        moments = List(momentCount) { moment(it) },
        bills = emptyList(),
    )

    private fun place(index: Int): PlaceDTO = PlaceDTO(
        id = "plc_$index",
        spaceId = "spc_demo",
        name = "地点 ${index + 1}",
        latitude = 30.0 + index,
        longitude = 120.0 + index,
        kind = "city",
        province = "",
        city = "",
        district = "",
        note = "",
        createdBy = "usr_demo",
        updatedAt = "2026-01-01T00:00:00.000Z",
    )

    private fun trip(index: Int): TripDTO = TripDTO(
        id = "trp_$index",
        spaceId = "spc_demo",
        slug = "trip-$index",
        title = "旅程 ${index + 1}",
        startDate = "2026-0${index + 1}-01",
        endDate = "2026-0${index + 1}-07",
        description = "",
        color = null,
        straightLegs = emptyList(),
        waypoints = emptyList(),
        createdBy = "usr_demo",
        dayCount = 7,
        placeIds = emptyList(),
        momentIds = emptyList(),
        photoCount = 0,
        drivingKm = 0.0,
        totalKm = 0.0,
        segments = emptyList(),
    )

    private fun moment(index: Int): MomentDTO = MomentDTO(
        id = "mom_$index",
        spaceId = "spc_demo",
        tripId = null,
        placeId = null,
        authorId = "usr_demo",
        authorName = "示例用户",
        authorAvatarColor = "#3b82f6",
        kind = MomentKind.MOMENT,
        occurredAt = "2026-01-02T10:00:00.000Z",
        dateKey = "2026-01-02",
        text = "时刻 ${index + 1}",
        cost = null,
        media = emptyList(),
        createdAt = "2026-01-02T10:00:00.000Z",
        updatedAt = "2026-01-02T10:00:00.000Z",
    )
}
