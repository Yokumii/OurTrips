package cn.yokumi.ourtrips.feature.editor

import cn.yokumi.ourtrips.core.model.BillKind
import cn.yokumi.ourtrips.core.model.CreateBillRequest
import cn.yokumi.ourtrips.core.network.KtorApiClient
import cn.yokumi.ourtrips.core.network.OurTripsJson
import cn.yokumi.ourtrips.core.text.DateText
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.content.TextContent
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.util.TimeZone
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BillEditorTest {

    @Test
    fun sanitizeAmountInputLimitsSingleDotAndTwoDecimals() {
        assertEquals("123.45", sanitizeAmountInput("123.4567"))
        assertEquals("0.5", sanitizeAmountInput(".5"))
        assertEquals("88.12", sanitizeAmountInput("a8b8.1.2.3"))
        assertEquals("", sanitizeAmountInput("abc"))
    }

    @Test
    fun formatIsoWithLocalOffsetFormatsPositiveAndNegativeTimeZones() {
        val shanghai = TimeZone.getTimeZone("GMT+08:00")
        assertEquals(
            "2026-05-02T14:30:00+08:00",
            DateText.formatIsoWithLocalOffset("2026-05-02", hour = 14, minute = 30, timeZone = shanghai),
        )
        val utcMinusFive = TimeZone.getTimeZone("GMT-05:00")
        assertEquals(
            "2026-05-02T09:05:00-05:00",
            DateText.formatIsoWithLocalOffset("2026-05-02", hour = 9, minute = 5, timeZone = utcMinusFive),
        )
    }

    @Test
    fun createAndDeleteBillUseExpectedEndpoints() = runTest {
        val seen = mutableListOf<Pair<HttpMethod, String>>()
        var capturedPostBody = ""
        val client = KtorApiClient(
            client = HttpClient(
                MockEngine { request ->
                    seen += request.method to request.url.encodedPath
                    if (request.method == HttpMethod.Post) {
                        capturedPostBody = (request.body as TextContent).text
                        respond(
                            content = """{"id":"bill_42"}""",
                            status = HttpStatusCode.Created,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    } else {
                        respond(
                            content = """{"ok":true}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }
                },
            ),
            json = OurTripsJson.default,
        )

        val id = client.createBill(
            slug = "org-demo",
            payload = CreateBillRequest(
                tripId = "trip_1",
                occurredAt = "2026-05-02T14:30:00+08:00",
                kind = BillKind.EXPENSE,
                amount = 188.5,
                currency = "CNY",
                category = "交通",
                note = "高铁票",
            ),
        )
        client.deleteBill(slug = "org-demo", billId = id)

        assertEquals("bill_42", id)
        assertTrue(capturedPostBody.contains(""""kind":"expense""""))
        assertTrue(capturedPostBody.contains(""""amount":188.5"""))
        assertEquals(
            listOf(
                HttpMethod.Post to "/api/spaces/org-demo/bills",
                HttpMethod.Delete to "/api/spaces/org-demo/bills/bill_42",
            ),
            seen,
        )
    }
}
