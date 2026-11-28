package cn.yokumi.ourtrips.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** QQ 头像地址解析规则，对齐 iOS AvatarResolver。 */
class AvatarResolverTest {

    @Test
    fun `numeric qq email resolves to its qq number`() {
        assertEquals("12345678", AvatarResolver.qqNumber("12345678@qq.com"))
    }

    @Test
    fun `qq email is matched case-insensitively`() {
        assertEquals("12345678", AvatarResolver.qqNumber("12345678@QQ.COM"))
    }

    @Test
    fun `alias qq email is rejected`() {
        assertNull(AvatarResolver.qqNumber("someone@qq.com"))
    }

    @Test
    fun `non qq emails and blanks are rejected`() {
        assertNull(AvatarResolver.qqNumber("user@example.com"))
        assertNull(AvatarResolver.qqNumber("   "))
        assertNull(AvatarResolver.qqNumber(null))
        assertNull(AvatarResolver.qqNumber("1234@qq.com"))
    }

    @Test
    fun `surrounding whitespace is trimmed before matching`() {
        // 与 iOS AvatarResolver 一致：先去首尾空白再做正则匹配。
        assertEquals("12345678", AvatarResolver.qqNumber(" 12345678@qq.com "))
    }

    @Test
    fun `avatar url embeds the qq number and size`() {
        assertEquals(
            "https://q1.qlogo.cn/g?b=qq&nk=12345678&s=640",
            AvatarResolver.qqAvatarUrl("12345678@qq.com"),
        )
        assertNull(AvatarResolver.qqAvatarUrl("user@example.com"))
    }
}
