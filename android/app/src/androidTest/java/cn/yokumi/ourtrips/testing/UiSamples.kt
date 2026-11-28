package cn.yokumi.ourtrips.testing

import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceRole
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.SpaceType
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.model.UserDTO

/** instrumented 测试用的最小数据；字段取值不影响被测逻辑，与 JVM 侧的 Fixtures 互不影响。 */
object UiSamples {

    fun user(id: String = "usr_test"): UserDTO = UserDTO(
        id = id,
        email = "user@example.com",
        name = "测试用户",
        avatarColor = "#3b82f6",
        createdAt = "2026-01-01T00:00:00.000Z",
    )

    fun space(
        slug: String = "trip-a",
        name: String = slug,
        type: SpaceType = SpaceType.PERSONAL,
        memberCount: Int = 1,
    ): SpaceDTO = SpaceDTO(
        id = "spc_$slug",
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
        slug: String = "trip-a",
        spaceName: String = slug,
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
        createdBy = "usr_test",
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
        createdBy = "usr_test",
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
        authorId = "usr_test",
        authorName = "测试用户",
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
