package cn.yokumi.ourtrips.core.network

import cn.yokumi.ourtrips.core.model.PatchField
import cn.yokumi.ourtrips.core.model.SpaceRole
import cn.yokumi.ourtrips.core.model.UpdateSpaceRequest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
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

class KtorSpaceMutationsTest {

    @Test
    fun updateSpaceExplicitlySendsNullWhenClearingMapboxToken() = runTest {
        var capturedMethod: HttpMethod? = null
        var capturedPath: String? = null
        var capturedBody = ""

        val client = mockClient { request ->
            capturedMethod = request.method
            capturedPath = request.url.encodedPath
            capturedBody = (request.body as TextContent).text
            respond(
                content = """{"spaces":[]}""",
                status = HttpStatusCode.OK,
                headers = jsonHeaders(),
            )
        }

        client.updateSpace(
            slug = "org-demo",
            payload = UpdateSpaceRequest(
                name = "家庭团",
                description = "一起旅行",
                mapboxToken = PatchField.Clear,
            ),
        )

        assertEquals(HttpMethod.Patch, capturedMethod)
        assertEquals("/api/spaces/org-demo", capturedPath)
        assertTrue(capturedBody.contains(""""name":"家庭团""""))
        assertTrue(capturedBody.contains(""""mapboxToken":null"""))
    }

    @Test
    fun updateSpaceOmitsMapboxTokenWhenUnchanged() = runTest {
        var capturedBody = ""

        val client = mockClient { request ->
            capturedBody = (request.body as TextContent).text
            respond(
                content = """{"spaces":[]}""",
                status = HttpStatusCode.OK,
                headers = jsonHeaders(),
            )
        }

        client.updateSpace(
            slug = "org-demo",
            payload = UpdateSpaceRequest(
                name = "家庭团",
                description = "仅改名称",
                mapboxToken = PatchField.Unchanged,
            ),
        )

        assertTrue(capturedBody.contains(""""name":"家庭团""""))
        assertFalse(capturedBody.contains(""""mapboxToken""""))
    }

    @Test
    fun createInviteAndSeedDemoUseExpectedEndpointsAndPayloads() = runTest {
        val seen = mutableListOf<Pair<HttpMethod, String>>()
        val client = mockClient { request ->
            seen += request.method to request.url.encodedPath
            val body = when (request.url.encodedPath) {
                "/api/spaces/org-demo/invites" ->
                    """{"invite":{"id":"inv1","code":"ABCD1234","role":"admin","maxUses":5,"usedCount":0,"createdAt":"2026-01-01T00:00:00Z"}}"""

                "/api/spaces/org-demo/seed-demo" ->
                    """{"ok":true,"placesCount":4,"tripsCount":1,"momentsCount":6}"""

                else -> """{"ok":true}"""
            }
            respond(content = body, status = HttpStatusCode.OK, headers = jsonHeaders())
        }

        val invite = client.createInvite(slug = "org-demo", role = "admin", maxUses = 5, expiresInDays = 7)
        client.deleteInvite(slug = "org-demo", inviteId = "inv1")
        client.removeMember(slug = "org-demo", userId = "usr2")
        val seed = client.seedDemo(slug = "org-demo")

        assertEquals("ABCD1234", invite.code)
        assertEquals(SpaceRole.ADMIN, invite.role)
        assertEquals(4, seed.placesCount)
        assertEquals(
            listOf(
                HttpMethod.Post to "/api/spaces/org-demo/invites",
                HttpMethod.Delete to "/api/spaces/org-demo/invites/inv1",
                HttpMethod.Delete to "/api/spaces/org-demo/members/usr2",
                HttpMethod.Post to "/api/spaces/org-demo/seed-demo",
            ),
            seen,
        )
    }

    private fun mockClient(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): KtorApiClient = KtorApiClient(
        client = HttpClient(MockEngine { request -> handler(request) }),
        json = OurTripsJson.default,
    )

    private fun jsonHeaders() = headersOf(HttpHeaders.ContentType, "application/json")
}
