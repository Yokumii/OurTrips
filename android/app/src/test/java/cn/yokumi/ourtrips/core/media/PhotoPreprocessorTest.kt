package cn.yokumi.ourtrips.core.media

import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoPreprocessorTest {

    @Test
    fun computeSampleSizeStaysAboveMaxLongEdge() {
        assertEquals(1, PhotoPreprocessor.computeSampleSize(1200, 900, 2048))
        assertEquals(1, PhotoPreprocessor.computeSampleSize(3000, 2000, 2048))
        assertEquals(2, PhotoPreprocessor.computeSampleSize(4096, 3072, 2048))
        assertEquals(4, PhotoPreprocessor.computeSampleSize(8192, 6144, 2048))
    }

    @Test
    fun computeTargetDimensionsPreservesAspectRatio() {
        assertEquals(1600 to 1200, PhotoPreprocessor.computeTargetDimensions(1600, 1200, 2048))
        assertEquals(2048 to 1536, PhotoPreprocessor.computeTargetDimensions(4096, 3072, 2048))
        assertEquals(1024 to 2048, PhotoPreprocessor.computeTargetDimensions(2000, 4000, 2048))
    }

    @Test
    fun convertExifDateToIsoHandlesExplicitAndFallbackOffsets() {
        val shanghai = TimeZone.getTimeZone("GMT+08:00")
        assertEquals(
            "2026-05-02T14:30:15+09:00",
            PhotoPreprocessor.convertExifDateToIso("2026:05:02 14:30:15", "+09:00", shanghai),
        )
        assertEquals(
            "2026-05-02T14:30:15+00:00",
            PhotoPreprocessor.convertExifDateToIso("2026:05:02 14:30:15", "Z", shanghai),
        )
        assertEquals(
            "2026-05-02T14:30:00+08:00",
            PhotoPreprocessor.convertExifDateToIso("2026:05:02 14:30", null, shanghai),
        )
        assertNull(PhotoPreprocessor.convertExifDateToIso("invalid", null, shanghai))
    }

    @Test
    fun convertExifDateToIsoUsesPhotoDateForDstOffset() {
        val losAngeles = TimeZone.getTimeZone("America/Los_Angeles")
        assertEquals(
            "2026-07-15T10:00:00-07:00",
            PhotoPreprocessor.convertExifDateToIso("2026:07:15 10:00:00", null, losAngeles),
        )
        assertEquals(
            "2026-01-15T10:00:00-08:00",
            PhotoPreprocessor.convertExifDateToIso("2026:01:15 10:00:00", null, losAngeles),
        )
    }

    @Test
    fun validateLatLngRejectsInvalidAndNullIsland() {
        assertEquals(30.25 to 120.15, PhotoPreprocessor.validateLatLng(30.25, 120.15))
        assertNull(PhotoPreprocessor.validateLatLng(0.0, 0.0))
        assertNull(PhotoPreprocessor.validateLatLng(91.0, 120.0))
        assertNull(PhotoPreprocessor.validateLatLng(30.0, -181.0))
        assertNull(PhotoPreprocessor.validateLatLng(Double.NaN, 120.0))
    }
}
