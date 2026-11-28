package cn.yokumi.ourtrips.core.config

import cn.yokumi.ourtrips.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerConfigTest {

    @Test
    fun `currentOrigin is the normalized build-time origin`() {
        assertEquals(
            ServerConfig.normalizeOrigin(BuildConfig.OURTRIPS_API_ORIGIN),
            ServerConfig.currentOrigin,
        )
    }

    @Test
    fun `keeps valid origins and drops a trailing slash`() {
        assertEquals("https://trips.yokumi.cn", ServerConfig.normalizeOrigin("https://trips.yokumi.cn"))
        assertEquals("https://trips.yokumi.cn", ServerConfig.normalizeOrigin("https://trips.yokumi.cn/"))
        assertEquals("https://trips.yokumi.cn", ServerConfig.normalizeOrigin("  https://trips.yokumi.cn  "))
        assertEquals("http://10.0.2.2:5173", ServerConfig.normalizeOrigin("http://10.0.2.2:5173"))
    }

    @Test
    fun `lowercases scheme and host and omits default ports`() {
        assertEquals("https://trips.yokumi.cn", ServerConfig.normalizeOrigin("HTTPS://Trips.Yokumi.CN:443/"))
        assertEquals("http://localhost", ServerConfig.normalizeOrigin("http://localhost:80"))
        assertEquals("https://trips.yokumi.cn:8443", ServerConfig.normalizeOrigin("https://trips.yokumi.cn:8443"))
    }

    @Test
    fun `rejects anything that is not a bare origin`() {
        val invalid = listOf(
            "",
            "trips.yokumi.cn",
            "ftp://trips.yokumi.cn",
            "https://user:password@trips.yokumi.cn",
            "https://trips.yokumi.cn/api",
            "https://trips.yokumi.cn/?a=1",
            "https://trips.yokumi.cn/#fragment",
            "https://trips.yokumi.cn:0",
            "https://trips.yokumi.cn:70000",
            "https://",
        )
        for (origin in invalid) {
            assertNull("expected invalid: \"$origin\"", ServerConfig.normalizeOrigin(origin))
        }
    }
}
