package cn.yokumi.ourtrips.feature.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoLightboxMathTest {

    @Test
    fun clampReturnsZeroAtBaseScaleOrEmptyContainer() {
        assertEquals(Offset.Zero, clampLightboxOffset(Offset(100f, -80f), IntSize(1000, 2000), 1f))
        assertEquals(Offset.Zero, clampLightboxOffset(Offset(100f, -80f), IntSize.Zero, 2.5f))
    }

    @Test
    fun clampConstrainsOffsetToScaledHalfExtent() {
        val container = IntSize(1000, 2000)
        // scale = 2.0 -> maxX = 500, maxY = 1000
        assertEquals(Offset(500f, -1000f), clampLightboxOffset(Offset(800f, -1500f), container, 2f))
        assertEquals(Offset(-120f, 340f), clampLightboxOffset(Offset(-120f, 340f), container, 2f))
    }

    @Test
    fun tapInsideImageRespectsFitBoundsAndBlankBackdrop() {
        val container = IntSize(1000, 2000)
        val landscape = IntSize(1200, 900) // Fit -> 1000x750, y in [625, 1375]
        assertTrue(isTapInsideLightboxImage(Offset(500f, 1000f), container, landscape, 1f, Offset.Zero))
        assertFalse(isTapInsideLightboxImage(Offset(500f, 200f), container, landscape, 1f, Offset.Zero))
        assertFalse(isTapInsideLightboxImage(Offset(500f, 1800f), container, landscape, 1f, Offset.Zero))

        // 放大 2 倍并向下偏移 300px -> y in [550, 2050]
        assertTrue(isTapInsideLightboxImage(Offset(500f, 700f), container, landscape, 2f, Offset(0f, 300f)))
        assertFalse(isTapInsideLightboxImage(Offset(500f, 100f), container, landscape, 2f, Offset(0f, 300f)))
    }
}
