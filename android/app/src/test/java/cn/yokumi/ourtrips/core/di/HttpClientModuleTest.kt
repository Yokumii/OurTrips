package cn.yokumi.ourtrips.core.di

import org.junit.Assert.assertEquals
import org.junit.Test

/** Debug HTTP 日志脱敏单元测试。 */
class HttpClientModuleTest {

    @Test
    fun `redactSensitiveQueryParams redacts access_token in url query`() {
        val raw = "REQUEST: https://api.mapbox.com/styles/v1/mapbox/dark-v11/tiles/512/3/4/5@2x" +
            "?access_token=pk.secret123"
        val expected = "REQUEST: https://api.mapbox.com/styles/v1/mapbox/dark-v11/tiles/512/3/4/5@2x" +
            "?access_token=REDACTED"
        assertEquals(expected, HttpClientModule.redactSensitiveQueryParams(raw))
    }

    @Test
    fun `redactSensitiveQueryParams preserves other query params and handles case`() {
        val raw = "GET https://example.com/tiles?style=light&ACCESS_TOKEN=tok_abc_456&sku=99\nMETHOD: GET"
        val expected = "GET https://example.com/tiles?style=light&ACCESS_TOKEN=REDACTED&sku=99\nMETHOD: GET"
        assertEquals(expected, HttpClientModule.redactSensitiveQueryParams(raw))
    }

    @Test
    fun `redactSensitiveQueryParams leaves unrelated urls unchanged`() {
        val raw = "REQUEST: https://ourtrips.example.com/api/spaces/demo?year=2026"
        assertEquals(raw, HttpClientModule.redactSensitiveQueryParams(raw))
    }
}
