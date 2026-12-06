package cn.yokumi.ourtrips.core.designsystem

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class BrandIconTest {

    @Test
    fun brandBadgeShapeUsesCanonicalSquircleCornerRatio() {
        val density = Density(density = 1f)
        val size = 80.dp
        val shape = brandBadgeShape(size)
        val expectedRadiusPx = 80f * 0.225f

        assertEquals(expectedRadiusPx, shape.topStart.toPx(Size(80f, 80f), density), 0.01f)
        assertEquals(expectedRadiusPx, shape.bottomEnd.toPx(Size(80f, 80f), density), 0.01f)
    }

    @Test
    fun brandIconStyleExposesAllThreeCrossPlatformVariants() {
        assertEquals(
            listOf(BrandIconStyle.Badge, BrandIconStyle.Mark, BrandIconStyle.Monochrome),
            BrandIconStyle.entries,
        )
    }
}
