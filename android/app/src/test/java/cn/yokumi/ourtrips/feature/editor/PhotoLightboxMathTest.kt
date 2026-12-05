package cn.yokumi.ourtrips.feature.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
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
}
