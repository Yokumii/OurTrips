package cn.yokumi.ourtrips.core.network

import cn.yokumi.ourtrips.core.model.CreateMomentRequest
import cn.yokumi.ourtrips.core.model.CreatePlaceRequest
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PatchField
import cn.yokumi.ourtrips.core.model.UpdateMomentRequest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.forms.MultiPartFormDataContent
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

class KtorMomentAndMediaTest {

    @Test
    fun updateMomentSerializesPatchFieldTriState() = runTest {
        var capturedBody = ""
        val client = KtorApiClient(
            client = HttpClient(
                MockEngine { request ->
                    capturedBody = (request.body as TextContent).text
                    respond(
                        content = """{"ok":true}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders(),
                    )
                },
            ),
            json = OurTripsJson.default,
        )

        client.updateMoment(
            slug = "org-demo",
            momentId = "mom_1",
            payload = UpdateMomentRequest(
                tripId = PatchField.Clear,
                placeId = PatchField.Unchanged,
                text = PatchField.Value("更新后的游记"),
                mediaIds = PatchField.Value(listOf("m1", "m2")),
            ),
        )

        assertTrue(capturedBody.contains(""""tripId":null"""))
        assertFalse(capturedBody.contains(""""placeId""""))
        assertTrue(capturedBody.contains(""""text":"更新后的游记""""))
        assertTrue(capturedBody.contains(""""mediaIds":["m1","m2"]"""))
    }

    @Test
    fun placeMomentAndMultipartUploadUseExpectedEndpoints() = runTest {
        val seen = mutableListOf<Pair<HttpMethod, String>>()
        var uploadWasMultipart = false
        val client = KtorApiClient(
            client = HttpClient(
                MockEngine { request ->
                    seen += request.method to request.url.encodedPath
                    when (request.url.encodedPath) {
                        "/api/spaces/org-demo/places" -> respond(
                            content =
                                """{"place":{"id":"p1","spaceId":"s1","name":"西湖","latitude":30.25,"longitude":120.15,"kind":"spot","province":"浙江省","city":"杭州市","district":"","note":"","createdBy":"u1","updatedAt":"2026-05-01T00:00:00Z"}}""",
                            status = HttpStatusCode.Created,
                            headers = jsonHeaders(),
                        )

                        "/api/spaces/org-demo/moments" -> respond(
                            content = """{"id":"mom_9"}""",
                            status = HttpStatusCode.Created,
                            headers = jsonHeaders(),
                        )

                        "/api/spaces/org-demo/media" -> {
                            uploadWasMultipart = request.body is MultiPartFormDataContent
                            respond(
                                content =
                                    """{"media":{"id":"med_7","url":"/api/spaces/org-demo/media/med_7","thumbUrl":"/api/spaces/org-demo/media/med_7?variant=thumb","mimeType":"image/jpeg","width":1200,"height":900,"sortOrder":0}}""",
                                status = HttpStatusCode.Created,
                                headers = jsonHeaders(),
                            )
                        }

                        "/api/spaces/org-demo/media/med_7" -> respond(
                            content = """{"error":"not found"}""",
                            status = HttpStatusCode.NotFound,
                            headers = jsonHeaders(),
                        )

                        else -> respond(
                            content = """{"ok":true}""",
                            status = HttpStatusCode.OK,
                            headers = jsonHeaders(),
                        )
                    }
                },
            ),
            json = OurTripsJson.default,
        )

        val place = client.createPlace(
            slug = "org-demo",
            payload = CreatePlaceRequest(name = "西湖", latitude = 30.25, longitude = 120.15, kind = "spot"),
        )
        val media = client.uploadMedia(
            slug = "org-demo",
            mainBytes = byteArrayOf(1, 2, 3),
            thumbBytes = byteArrayOf(4, 5),
            width = 1200,
            height = 900,
            mainMimeType = "image/png",
            thumbMimeType = "image/webp",
        )
        val momentId = client.createMoment(
            slug = "org-demo",
            payload = CreateMomentRequest(
                placeId = place.id,
                kind = MomentKind.MOMENT,
                occurredAt = "2026-05-01T10:00:00+08:00",
                text = "断桥晴雪",
                mediaIds = listOf(media.id),
            ),
        )
        client.deleteMoment(slug = "org-demo", momentId = momentId)
        client.deletePlace(slug = "org-demo", placeId = place.id)
        // 未绑定媒体清理遇到 404 时应静默忽略，不抛异常。
        client.deleteUnboundMedia(slug = "org-demo", mediaId = media.id)

        assertTrue(uploadWasMultipart)
        assertEquals("p1", place.id)
        assertEquals("med_7", media.id)
        assertEquals("mom_9", momentId)
        assertEquals(
            listOf(
                HttpMethod.Post to "/api/spaces/org-demo/places",
                HttpMethod.Post to "/api/spaces/org-demo/media",
                HttpMethod.Post to "/api/spaces/org-demo/moments",
                HttpMethod.Delete to "/api/spaces/org-demo/moments/mom_9",
                HttpMethod.Delete to "/api/spaces/org-demo/places/p1",
                HttpMethod.Delete to "/api/spaces/org-demo/media/med_7",
            ),
            seen,
        )
    }

    private fun jsonHeaders() = headersOf(HttpHeaders.ContentType, "application/json")
}
