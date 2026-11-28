package cn.yokumi.ourtrips.core.deeplink

import cn.yokumi.ourtrips.core.config.ServerConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 深链解析的全分支测试，对齐 iOS DeepLinkRouter 的行为。 */
class DeepLinkParserTest {

    private val origin: String = ServerConfig.currentOrigin

    // ---- 自定义 scheme ----

    @Test
    fun `custom scheme invite with host and code`() {
        val link = DeepLinkParser.parse("ourtrips://invite/ABCD2345", origin) as AppDeepLink.Invite
        assertEquals("ABCD2345", link.invite.code)
    }

    @Test
    fun `custom scheme invite code is uppercased`() {
        val link = DeepLinkParser.parse("ourtrips://invite/abcd2345", origin) as AppDeepLink.Invite
        assertEquals("ABCD2345", link.invite.code)
    }

    @Test
    fun `custom scheme invite with query code`() {
        val link = DeepLinkParser.parse("ourtrips://invite?code=ABCD2345", origin) as AppDeepLink.Invite
        assertEquals("ABCD2345", link.invite.code)
    }

    @Test
    fun `custom scheme invite with empty host and path code`() {
        val link = DeepLinkParser.parse("ourtrips:///invite/ABCD2345", origin) as AppDeepLink.Invite
        assertEquals("ABCD2345", link.invite.code)
    }

    @Test
    fun `custom scheme space link with tab`() {
        val link = DeepLinkParser.parse("ourtrips://s/family-trip/calendar", origin) as AppDeepLink.Space
        assertEquals("family-trip", link.slug)
        assertEquals(SpaceTab.CALENDAR, link.tab)
    }

    @Test
    fun `custom scheme space link without tab`() {
        val link = DeepLinkParser.parse("ourtrips://s/family-trip", origin) as AppDeepLink.Space
        assertEquals("family-trip", link.slug)
        assertNull(link.tab)
    }

    @Test
    fun `custom scheme trips alias maps to the trips tab`() {
        val link = DeepLinkParser.parse("ourtrips://s/family-trip/trip", origin) as AppDeepLink.Space
        assertEquals(SpaceTab.TRIPS, link.tab)
    }

    @Test
    fun `unknown tab segment is dropped instead of rejecting the link`() {
        val link = DeepLinkParser.parse("ourtrips://s/family-trip/unknown", origin) as AppDeepLink.Space
        assertEquals("family-trip", link.slug)
        assertNull(link.tab)
    }

    @Test
    fun `custom scheme space link with empty host and path`() {
        val link = DeepLinkParser.parse("ourtrips:///s/family-trip/review", origin) as AppDeepLink.Space
        assertEquals("family-trip", link.slug)
        assertEquals(SpaceTab.REVIEW, link.tab)
    }

    @Test
    fun `custom scheme link with mismatched origin query is rejected`() {
        assertNull(DeepLinkParser.parse("ourtrips://invite/ABCD2345?origin=https://other.example", origin))
    }

    @Test
    fun `custom scheme link with matching origin query is accepted`() {
        val link = DeepLinkParser.parse("ourtrips://invite/ABCD2345?origin=${origin}", origin)
        assertEquals(AppDeepLink.Invite::class, link!!::class)
    }

    @Test
    fun `custom scheme unknown host is rejected`() {
        assertNull(DeepLinkParser.parse("ourtrips://settings/general", origin))
    }

    // ---- 邀请码清洗 ----

    @Test
    fun `invite code that is too short is rejected`() {
        assertNull(DeepLinkParser.parse("ourtrips://invite/A", origin))
    }

    @Test
    fun `invite code that is too long is rejected`() {
        assertNull(DeepLinkParser.parse("ourtrips://invite/${"A".repeat(65)}", origin))
    }

    @Test
    fun `invite code with illegal characters is rejected`() {
        assertNull(DeepLinkParser.parse("ourtrips://invite/ABCD 2345", origin))
        assertNull(DeepLinkParser.parse("ourtrips://invite/ABCD@2345", origin))
    }

    @Test
    fun `invite code keeps dash and underscore`() {
        val link = DeepLinkParser.parse("ourtrips://invite/ab_cd-ef", origin) as AppDeepLink.Invite
        assertEquals("AB_CD-EF", link.invite.code)
    }

    // ---- 网页链接 ----

    @Test
    fun `https invite link on the build origin is accepted`() {
        val link = DeepLinkParser.parse("$origin/invite/ABCD2345", origin) as AppDeepLink.Invite
        assertEquals("ABCD2345", link.invite.code)
    }

    @Test
    fun `https space link on the build origin is accepted`() {
        val link = DeepLinkParser.parse("$origin/s/family-trip/map", origin) as AppDeepLink.Space
        assertEquals("family-trip", link.slug)
        assertEquals(SpaceTab.MAP, link.tab)
    }

    @Test
    fun `https link on a foreign origin is rejected`() {
        assertNull(DeepLinkParser.parse("https://other.example/invite/ABCD2345", origin))
    }

    @Test
    fun `https link with credentials is rejected`() {
        val host = ServerConfig.currentOrigin.removePrefix("https://")
        assertNull(DeepLinkParser.parse("https://user:pass@$host/invite/ABCD2345", origin))
    }

    @Test
    fun `https link with explicit default port still matches the origin`() {
        if (!origin.startsWith("https://")) return
        val link = DeepLinkParser.parse("${origin.removeSuffix("/")}:443/invite/ABCD2345", origin)
        assertEquals(AppDeepLink.Invite::class, link!!::class)
    }

    @Test
    fun `http link on the local debug origin is accepted`() {
        if (!origin.startsWith("http://")) return
        val link = DeepLinkParser.parse("$origin/invite/ABCD2345", origin) as AppDeepLink.Invite
        assertEquals("ABCD2345", link.invite.code)
    }

    @Test
    fun `non http schemes are rejected`() {
        assertNull(DeepLinkParser.parse("ftp://example.com/invite/ABCD2345", origin))
        assertNull(DeepLinkParser.parse("file:///invite/ABCD2345", origin))
    }

    @Test
    fun `malformed url text is rejected`() {
        assertNull(DeepLinkParser.parse("不是链接", origin))
    }

    // ---- 粘贴文本提取 ----

    @Test
    fun `extract returns the plain code unchanged`() {
        assertEquals("ABCD2345", DeepLinkParser.extractInviteCode("ABCD2345", origin))
    }

    @Test
    fun `extract pulls the code from a pasted link`() {
        assertEquals("ABCD2345", DeepLinkParser.extractInviteCode("$origin/invite/ABCD2345", origin))
    }

    @Test
    fun `extract pulls the code from text containing a link`() {
        assertEquals(
            "ABCD2345",
            DeepLinkParser.extractInviteCode("加入 OurTrips：$origin/invite/ABCD2345", origin),
        )
    }

    @Test
    fun `extract falls back to the raw input for ordinary text`() {
        assertEquals("随意文字", DeepLinkParser.extractInviteCode("随意文字", origin))
    }

    // ---- 构建链接 ----

    @Test
    fun `custom scheme invite url round trips through the parser`() {
        val url = DeepLinkParser.customSchemeInviteUrl(code = "ABCD2345")
        val link = DeepLinkParser.parse(url, origin) as AppDeepLink.Invite
        assertEquals("ABCD2345", link.invite.code)
    }
}
