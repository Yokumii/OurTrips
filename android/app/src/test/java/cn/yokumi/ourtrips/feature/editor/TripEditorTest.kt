package cn.yokumi.ourtrips.feature.editor

import cn.yokumi.ourtrips.core.model.CreateTripRequest
import cn.yokumi.ourtrips.core.model.PatchField
import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.core.model.StraightLeg
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.model.UpdateTripRequest
import cn.yokumi.ourtrips.core.network.KtorApiClient
import cn.yokumi.ourtrips.core.network.OurTripsJson
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.content.TextContent
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TripEditorTest {

    @Test
    fun moveWaypointReordersWithinBounds() {
        val list = listOf("p1", "p2", "p3")
        assertEquals(listOf("p2", "p1", "p3"), moveWaypoint(list, 1, -1))
        assertEquals(listOf("p1", "p3", "p2"), moveWaypoint(list, 1, +1))
        assertEquals(list, moveWaypoint(list, 0, -1))
        assertEquals(list, moveWaypoint(list, 2, +1))
    }

    @Test
    fun normalizeStraightLegCoercesCarToPlane() {
        val carLeg = StraightLeg(from = "p1", to = "p2", mode = RouteMode.CAR)
        val trainLeg = StraightLeg(from = "p1", to = "p2", mode = RouteMode.TRAIN)
        assertEquals(RouteMode.PLANE, normalizeStraightLeg(carLeg).mode)
        assertEquals(RouteMode.TRAIN, normalizeStraightLeg(trainLeg).mode)
    }

    @Test
    fun buildTripUpdateRequestSendsOnlyChangedFieldsAndPreservesAutoColor() {
        val existing = TripDTO(
            id = "trp_1",
            spaceId = "spc_1",
            slug = "spring",
            title = "春游",
            startDate = "2026-04-01",
            endDate = "2026-04-03",
            description = "杭州",
            color = null,
            straightLegs = emptyList(),
            waypoints = listOf("p1", "p2"),
            createdBy = "u1",
            dayCount = 3,
            placeIds = listOf("p1", "p2"),
            momentIds = emptyList(),
            photoCount = 0,
            drivingKm = 0.0,
            totalKm = 0.0,
            segments = emptyList(),
        )

        val titleOnly = buildTripUpdateRequest(
            existing = existing,
            title = "江南春游",
            startDate = "2026-04-01",
            endDate = "2026-04-03",
            description = "杭州",
            colorHex = "#2563EB",
            colorDirty = false,
            straightLegs = emptyList(),
            waypoints = listOf("p1", "p2"),
        )
        assertEquals(PatchField.Value("江南春游"), titleOnly.title)
        assertEquals(PatchField.Unchanged, titleOnly.startDate)
        assertEquals(PatchField.Unchanged, titleOnly.color)
        assertEquals(PatchField.Unchanged, titleOnly.waypoints)

        val colorChanged = buildTripUpdateRequest(
            existing = existing,
            title = "春游",
            startDate = "2026-04-01",
            endDate = "2026-04-03",
            description = "杭州",
            colorHex = "#2563EB",
            colorDirty = true,
            straightLegs = emptyList(),
            waypoints = listOf("p1", "p2"),
        )
        assertEquals(PatchField.Unchanged, colorChanged.title)
        assertEquals(PatchField.Value("#2563EB"), colorChanged.color)
    }

    @Test
    fun tripCrudAndSyncRoutesUseExpectedEndpoints() = runTest {
        val seen = mutableListOf<Pair<HttpMethod, String>>()
        var patchBody = ""
        val client = KtorApiClient(
            client = HttpClient(
                MockEngine { request ->
                    seen += request.method to request.url.encodedPath
                    when {
                        request.method == HttpMethod.Post && request.url.encodedPath == "/api/spaces/org-demo/trips" ->
                            respond(
                                content = """{"id":"trp_8","slug":"autumn-kyoto"}""",
                                status = HttpStatusCode.Created,
                                headers = jsonHeaders(),
                            )

                        request.method == HttpMethod.Patch -> {
                            patchBody = (request.body as TextContent).text
                            respond(content = """{"ok":true}""", status = HttpStatusCode.OK, headers = jsonHeaders())
                        }

                        request.url.encodedPath == "/api/spaces/org-demo/routes/sync" ->
                            respond(
                                content = """{"fetched":3,"failed":0}""",
                                status = HttpStatusCode.OK,
                                headers = jsonHeaders(),
                            )

                        else ->
                            respond(content = """{"ok":true}""", status = HttpStatusCode.OK, headers = jsonHeaders())
                    }
                },
            ),
            json = OurTripsJson.default,
        )

        val created = client.createTrip(
            slug = "org-demo",
            payload = CreateTripRequest(
                title = "京都赏枫",
                startDate = "2026-11-10",
                endDate = "2026-11-15",
                description = "红叶季",
                color = "#2563EB",
                straightLegs = listOf(StraightLeg(from = "p1", to = "p2", mode = RouteMode.PLANE)),
                waypoints = listOf("p1", "p2"),
            ),
        )
        client.updateTrip(
            slug = "org-demo",
            tripId = created.id,
            payload = UpdateTripRequest(
                title = PatchField.Value("京都赏枫五日"),
                color = PatchField.Unchanged,
            ),
        )
        val sync = client.syncRoutes("org-demo")
        client.deleteTrip(slug = "org-demo", tripId = created.id)

        assertEquals("trp_8", created.id)
        assertTrue(patchBody.contains(""""title":"京都赏枫五日""""))
        assertFalse(patchBody.contains(""""color""""))
        assertEquals(3, sync.fetched)
        assertEquals(
            listOf(
                HttpMethod.Post to "/api/spaces/org-demo/trips",
                HttpMethod.Patch to "/api/spaces/org-demo/trips/trp_8",
                HttpMethod.Post to "/api/spaces/org-demo/routes/sync",
                HttpMethod.Delete to "/api/spaces/org-demo/trips/trp_8",
            ),
            seen,
        )
    }

    private fun jsonHeaders() = headersOf(HttpHeaders.ContentType, "application/json")
}
