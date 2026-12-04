package cn.yokumi.ourtrips.core.network

import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.config.ServerConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.net.ConnectException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KtorApiClientTest {

    private val json = OurTripsJson.default
    private val requests = mutableListOf<HttpRequestData>()

    private fun MockRequestHandleScope.jsonResponse(body: String, status: HttpStatusCode = HttpStatusCode.OK) = respond(
        body.encodeToByteArray(),
        status,
        headersOf(HttpHeaders.ContentType, listOf(ContentType.Application.Json.toString())),
    )

    private fun MockRequestHandleScope.unauthorized() =
        jsonResponse("""{"error":"请先登录"}""", HttpStatusCode.Unauthorized)

    // 每个请求先被记录下来，再交给测试给出的处理逻辑。
    private fun apiClient(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): KtorApiClient = KtorApiClient(
        HttpClient(
            MockEngine { request ->
                requests += request
                handler(request)
            },
        ),
        json,
    )

    private suspend inline fun <reified T : Throwable> expectError(block: suspend () -> Unit): T {
        try {
            block()
        } catch (error: Throwable) {
            if (error is T) return error
            throw AssertionError("Expected ${T::class.simpleName} but got $error", error)
        }
        throw AssertionError("Expected ${T::class.simpleName} but no error was thrown")
    }

    // 取出字符串资源消息的格式化参数。
    private fun messageArgs(error: ApiError): List<Any> = (error.userMessage as AppMessage.Resource).args.toList()

    @Test
    fun `sends the bearer token and the request goes to the configured origin`() = runTest {
        val api = apiClient {
            jsonResponse(
                """{"user":null,"spaces":[],"allowRegistration":true,"hasUsers":false,"hasGlobalMapboxToken":false}""",
            )
        }
        api.setToken("t1")

        val me = api.me()

        val request = requests.single()
        assertEquals("${ServerConfig.currentOrigin}/api/auth/me", request.url.toString())
        assertEquals("Bearer t1", request.headers[HttpHeaders.Authorization])
        assertEquals("application/json", request.headers[HttpHeaders.Accept])
        assertNull(me.user)
    }

    @Test
    fun `does not send an Authorization header when logged out`() = runTest {
        val api = apiClient { jsonResponse("""{"user":null,"spaces":[]}""") }
        api.setToken("")

        api.me()

        assertNull(requests.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun `login asks for a bearer token and sends JSON credentials`() = runTest {
        val api = apiClient {
            jsonResponse(
                """{"user":{"id":"u1","email":"a@b.c","name":"A","avatarColor":"#000000","createdAt":"2026-01-01"},
                    "spaces":[],"token":"abc","expiresAt":"2026-02-01T00:00:00.000Z"}""",
            )
        }

        val response = api.login(email = "a@b.c", password = "pw")

        val request = requests.single()
        assertEquals("/api/auth/login", request.url.encodedPath)
        assertEquals("bearer", request.headers["X-Auth-Mode"])
        assertTrue(request.body.toByteArray().decodeToString().contains(""""password":"pw""""))
        assertEquals("abc", response.token)
    }

    @Test
    fun `register omits a missing invite code`() = runTest {
        val api = apiClient {
            jsonResponse(
                """{"user":{"id":"u1","email":"a@b.c","name":"A","avatarColor":"#000000","createdAt":"2026-01-01"},"spaces":[]}""",
            )
        }

        api.register(email = "a@b.c", name = "A", password = "pw", inviteCode = null)

        val body = requests.single().body.toByteArray().decodeToString()
        assertFalse(body, body.contains("inviteCode"))
        assertTrue(body, body.contains(""""name":"A""""))
    }

    @Test
    fun `http errors prefer the message returned by the server`() = runTest {
        val api = apiClient { jsonResponse("""{"error":"邮箱或密码不正确"}""", HttpStatusCode.BadRequest) }

        val error = expectError<ApiError.Http> { api.login(email = "a@b.c", password = "x") }

        assertEquals(400, error.statusCode)
        assertEquals(AppMessage.Plain("邮箱或密码不正确"), error.userMessage)
    }

    @Test
    fun `http errors without a readable message fall back to the status code`() = runTest {
        val notFound = apiClient { respond("<html>404</html>".encodeToByteArray(), HttpStatusCode.NotFound) }
        val unavailable = apiClient { respond("".encodeToByteArray(), HttpStatusCode.ServiceUnavailable) }

        val notFoundError = expectError<ApiError.Http> { notFound.getSnapshot("a") }
        val unavailableError = expectError<ApiError.Http> { unavailable.getSnapshot("a") }

        assertEquals(R.string.error_not_found, (notFoundError.userMessage as AppMessage.Resource).id)
        assertEquals(R.string.error_http, (unavailableError.userMessage as AppMessage.Resource).id)
        assertEquals(listOf<Any>(503), messageArgs(unavailableError))
    }

    @Test
    fun `a 401 for the current token notifies the unauthorized handler`() = runTest {
        var notifications = 0
        val api = apiClient { unauthorized() }
        api.setToken("t1")
        api.setUnauthorizedHandler { notifications += 1 }

        val error = expectError<ApiError.Http> { api.getSnapshot("a") }

        assertTrue(error.isUnauthorized)
        assertEquals(1, notifications)
    }

    @Test
    fun `a late 401 for a token that was replaced does not log out the new session`() = runTest {
        lateinit var api: KtorApiClient
        // 请求在途时用户重新登录：处理请求之前令牌已经换成 t2。
        api = apiClient {
            api.setToken("t2")
            unauthorized()
        }
        api.setToken("t1")
        var notifications = 0
        api.setUnauthorizedHandler { notifications += 1 }

        expectError<ApiError.Http> { api.getSnapshot("a") }

        assertEquals(0, notifications)
    }

    @Test
    fun `a 401 while checking the session at startup does not notify`() = runTest {
        val api = apiClient { unauthorized() }
        api.setToken("expired")
        var notifications = 0
        api.setUnauthorizedHandler { notifications += 1 }

        expectError<ApiError.Http> { api.me() }

        assertEquals(0, notifications)
    }

    @Test
    fun `connection failures become network errors`() = runTest {
        val api = apiClient { throw ConnectException("connection refused") }

        val error = expectError<ApiError.Network> { api.listSpaces() }

        assertEquals(R.string.error_network, (error.userMessage as AppMessage.Resource).id)
        assertEquals("connection refused", messageArgs(error).single())
    }

    @Test
    fun `a response that cannot be decoded becomes a decoding error`() = runTest {
        val api = apiClient { jsonResponse("""{"spaces": "not-a-list"}""") }

        val error = expectError<ApiError.Decoding> { api.listSpaces() }

        assertEquals(R.string.error_decoding, (error.userMessage as AppMessage.Resource).id)
    }

    @Test
    fun `invite codes are trimmed and uppercased`() = runTest {
        val api = apiClient {
            jsonResponse(
                """{"code":"ABCD2345","role":"member","spaceName":"团队","spaceSlug":"team","spaceDescription":""}""",
            )
        }

        val preview = api.previewInvite("  abcd2345 ")

        assertEquals("/api/auth/invites/ABCD2345", requests.single().url.encodedPath)
        assertEquals("ABCD2345", preview.code)
    }

    @Test
    fun `path segments are percent-encoded so a slug cannot change the route`() = runTest {
        val api = apiClient {
            jsonResponse(
                """{"space":{"id":"s","slug":"x","name":"X","type":"personal","description":"","role":"owner",
                    "memberCount":1,"hasMapboxToken":false,"createdAt":"2026-01-01"},
                    "effectiveMapboxToken":"","members":[],"places":[],"trips":[],"moments":[],"bills":[]}""",
            )
        }

        api.getSnapshot("a b/c?d")

        assertEquals("/api/spaces/a%20b%2Fc%3Fd/snapshot", requests.single().url.encodedPath)
    }

    @Test
    fun `logout never throws`() = runTest {
        val api = apiClient { jsonResponse("""{"error":"服务器内部错误"}""", HttpStatusCode.InternalServerError) }

        api.logout()

        assertEquals("/api/auth/logout", requests.single().url.encodedPath)
    }
}
