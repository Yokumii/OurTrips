package cn.yokumi.ourtrips.core.media

import org.junit.Assert.assertEquals
import org.junit.Test

/** SVG 光栅化尺寸推导：文档宽高、viewBox 兜底、屏幕密度缩放与长边上限。 */
class MediaPayloadTest {

    @Test
    fun `fixed document size scales with density and clamps the longest edge`() {
        val size = resolveSvgRenderSize(
            docWidth = 800f,
            docHeight = 600f,
            viewBoxWidth = 800f,
            viewBoxHeight = 600f,
            density = 3f,
        )

        assertEquals(SvgRenderSize(width = 1280, height = 960), size)
    }

    @Test
    fun `fixed document size below limit keeps exact density-scaled dimensions`() {
        val size = resolveSvgRenderSize(
            docWidth = 800f,
            docHeight = 600f,
            viewBoxWidth = 800f,
            viewBoxHeight = 600f,
            density = 1f,
        )

        assertEquals(SvgRenderSize(width = 800, height = 600), size)
    }

    @Test
    fun `viewBox aspect ratio is preserved when document width and height are omitted`() {
        val size = resolveSvgRenderSize(
            docWidth = null,
            docHeight = null,
            viewBoxWidth = 400f,
            viewBoxHeight = 200f,
            density = 2f,
        )

        assertEquals(SvgRenderSize(width = 800, height = 400), size)
    }

    @Test
    fun `single specified dimension derives the other edge from viewBox`() {
        val fromWidth = resolveSvgRenderSize(
            docWidth = 300f,
            docHeight = null,
            viewBoxWidth = 400f,
            viewBoxHeight = 200f,
            density = 2f,
        )
        val fromHeight = resolveSvgRenderSize(
            docWidth = null,
            docHeight = 150f,
            viewBoxWidth = 400f,
            viewBoxHeight = 200f,
            density = 2f,
        )

        assertEquals(SvgRenderSize(width = 600, height = 300), fromWidth)
        assertEquals(SvgRenderSize(width = 600, height = 300), fromHeight)
    }

    @Test
    fun `missing dimensions fall back to default square and invalid density falls back to 1x`() {
        val fallback = resolveSvgRenderSize(
            docWidth = null,
            docHeight = null,
            viewBoxWidth = null,
            viewBoxHeight = null,
            density = 0f,
        )
        val nonFinite = resolveSvgRenderSize(
            docWidth = 200f,
            docHeight = 100f,
            viewBoxWidth = null,
            viewBoxHeight = null,
            density = Float.NaN,
        )

        assertEquals(SvgRenderSize(width = 512, height = 512), fallback)
        assertEquals(SvgRenderSize(width = 200, height = 100), nonFinite)
    }
}
