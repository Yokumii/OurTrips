package cn.yokumi.ourtrips.core.model

import cn.yokumi.ourtrips.core.network.OurTripsJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DtosJsonTest {

    private val json = OurTripsJson.default

    @Test
    fun `unknown enum values fall back instead of failing`() {
        val snapshot = json.decodeFromString<SpaceSnapshotDTO>(
            """
            {
              "space": {"id": "s1", "slug": "a", "name": "A", "type": "team", "description": "", "role": "guest",
                        "memberCount": 1, "hasMapboxToken": false, "createdAt": "2026-01-01"},
              "effectiveMapboxToken": "",
              "members": [],
              "places": [],
              "trips": [{"id": "t1", "spaceId": "s1", "slug": "t", "title": "T", "startDate": "2026-01-01", "endDate": "2026-01-02",
                         "description": "", "straightLegs": [{"from": "p1", "to": "p2", "mode": "boat"}], "waypoints": [],
                         "createdBy": "u1", "dayCount": 2, "placeIds": [], "momentIds": [], "photoCount": 0, "drivingKm": 0, "totalKm": 0,
                         "segments": []}],
              "moments": [{"id": "m1", "spaceId": "s1", "authorId": "u1", "authorName": "U", "authorAvatarColor": "#000000", "kind": "live",
                           "occurredAt": "2026-01-01T10:00:00+08:00", "dateKey": "2026-01-01", "text": "", "media": [],
                           "createdAt": "2026-01-01", "updatedAt": "2026-01-01",
                           "cost": {"kind": "drink", "items": ["咖啡"], "verdict": "meh", "amount": 12.5}}],
              "bills": [{"id": "b1", "spaceId": "s1", "authorId": "u1", "authorName": "U", "authorAvatarColor": "#000000",
                         "occurredAt": "2026-01-01T10:00:00+08:00", "dateKey": "2026-01-01", "kind": "charge", "amount": 30,
                         "currency": "CNY", "category": "交通", "note": ""}]
            }
            """.trimIndent(),
        )

        assertEquals(SpaceType.UNKNOWN, snapshot.space.type)
        assertEquals(SpaceRole.UNKNOWN, snapshot.space.role)
        assertFalse(snapshot.space.isAdmin)
        assertEquals(RouteMode.CAR, snapshot.trips.single().straightLegs.single().mode)
        val moment = snapshot.moments.single()
        assertEquals(MomentKind.MOMENT, moment.kind)
        assertEquals(CostKind.GENERAL, moment.cost?.kind)
        assertEquals(CostVerdict.OK, moment.cost?.verdict)
        assertEquals(listOf("咖啡"), moment.cost?.items)
        assertEquals(12.5, moment.cost?.amount ?: 0.0, 0.0)
        assertEquals(BillKind.EXPENSE, snapshot.bills.single().kind)
    }

    @Test
    fun `missing optional fields decode to defaults`() {
        val cost = json.decodeFromString<CostInfo>("""{"amount": 20}""")

        assertEquals(CostKind.GENERAL, cost.kind)
        assertEquals(emptyList<String>(), cost.items)
        assertEquals(null, cost.verdict)
        assertEquals(null, cost.people)
        assertEquals("CNY", cost.currency)
    }

    @Test
    fun `ignores fields the client does not know`() {
        val response = json.decodeFromString<AuthMeResponse>(
            """{"user": null, "spaces": [], "allowRegistration": true, "hasUsers": false,
                "hasGlobalMapboxToken": false, "someFutureField": 1}""",
        )

        assertEquals(null, response.user)
        assertFalse(response.hasUsers)
    }

    @Test
    fun `enums are written back as the raw backend values`() {
        assertEquals(""""owner"""", json.encodeToString(SpaceRole.OWNER))
        assertEquals(""""plane"""", json.encodeToString(RouteMode.PLANE))
    }

    @Test
    fun `request bodies omit null fields but keep default values`() {
        val body = json.encodeToString(
            RegisterRequest(email = "a@b.c", name = "A", password = "secret", inviteCode = null),
        )

        assertFalse(body, body.contains("inviteCode"))
        assertTrue(body, body.contains(""""email":"a@b.c""""))
    }

    @Test
    fun `derived properties mirror the iOS DTO helpers`() {
        val place = PlaceDTO(
            id = "p", spaceId = "s", name = "西湖", latitude = 30.0, longitude = 120.0, kind = "park",
            province = "浙江省", city = "杭州市", district = "西湖区", note = "", station = null,
            createdBy = "u", updatedAt = "2026-01-01",
        )
        assertEquals("浙江省 · 杭州市 · 西湖区", place.regionText)

        val space = SpaceDTO(
            id = "s", slug = "s", name = "团队", type = SpaceType.ORGANIZATION, description = "",
            role = SpaceRole.ADMIN, memberCount = 2, hasMapboxToken = false, mapboxToken = null,
            createdAt = "2026-01-01",
        )
        assertTrue(space.isOrganization)
        assertTrue(space.isAdmin)
    }

    @Test
    fun `trip coversYear and moment year handle cross-year and malformed dates`() {
        val crossYear = TripDTO(
            id = "t1", spaceId = "s", slug = "t1", title = "跨年", startDate = "2024-12-28", endDate = "2026-01-03",
            description = "", color = null, straightLegs = emptyList(), waypoints = emptyList(), createdBy = "u",
            dayCount = 372, placeIds = emptyList(), momentIds = emptyList(), photoCount = 0, drivingKm = 0.0,
            totalKm = 0.0, segments = emptyList(),
        )
        assertEquals(2024, crossYear.startYear)
        assertEquals(2026, crossYear.endYear)
        assertFalse(crossYear.coversYear(2023))
        assertTrue(crossYear.coversYear(2024))
        assertTrue(crossYear.coversYear(2025))
        assertTrue(crossYear.coversYear(2026))
        assertFalse(crossYear.coversYear(2027))

        val malformed = crossYear.copy(startDate = "未知", endDate = "")
        assertEquals(0, malformed.startYear)
        assertEquals(0, malformed.endYear)
        assertFalse(malformed.coversYear(2026))
        assertTrue(malformed.coversYear(0))

        val moment = MomentDTO(
            id = "m1", spaceId = "s", authorId = "u", authorName = "U", authorAvatarColor = "#000000",
            kind = MomentKind.MOMENT, occurredAt = "2026-05-02T10:00:00Z", dateKey = "2026-05-02",
            text = "", media = emptyList(), createdAt = "2026-05-02", updatedAt = "2026-05-02",
        )
        assertEquals(2026, moment.year)
        assertEquals(null, moment.copy(dateKey = "bad").year)
        assertEquals(null, moment.copy(dateKey = "").year)
    }
}
