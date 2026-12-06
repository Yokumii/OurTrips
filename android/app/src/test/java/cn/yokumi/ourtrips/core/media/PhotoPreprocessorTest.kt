package cn.yokumi.ourtrips.core.media

import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoPreprocessorTest {

    @Test
    fun computeSampleSizeStaysAboveTargetLongEdge() {
        assertEquals(1, PhotoPreprocessor.computeSampleSize(1200, 900, 2560))
        assertEquals(1, PhotoPreprocessor.computeSampleSize(4032, 3024, 2560))
        assertEquals(2, PhotoPreprocessor.computeSampleSize(5120, 3840, 2560))
        assertEquals(4, PhotoPreprocessor.computeSampleSize(10240, 7680, 2560))
    }

    @Test
    fun computeTargetDimensionsPreservesAspectRatioForStandardPhotos() {
        assertEquals(1600 to 1200, PhotoPreprocessor.computeTargetDimensions(1600, 1200))
        assertEquals(2560 to 1920, PhotoPreprocessor.computeTargetDimensions(4096, 3072))
        assertEquals(1280 to 2560, PhotoPreprocessor.computeTargetDimensions(2000, 4000))
    }

    @Test
    fun computeTargetDimensionsProtectsLongScreenshotsAndPanoramas() {
        // 中等长截图（4.86MP <= 6.55MP 且长边 <= 6144）：完整保留原分辨率，避免文字糊掉。
        assertEquals(1080 to 4500, PhotoPreprocessor.computeTargetDimensions(1080, 4500))

        // 超长截图（1080×9000，宽高比 8.33）：按 6144 长边缩放，短边保持 737px 清晰可读。
        val (longW, longH) = PhotoPreprocessor.computeTargetDimensions(1080, 9000)
        assertEquals(737, longW)
        assertEquals(6144, longH)

        // 超高像素全景（12000×4000，48MP）：按总像素上限 ~6.55MP 等比收缩。
        val (panoW, panoH) = PhotoPreprocessor.computeTargetDimensions(12000, 4000)
        assertTrue(panoW <= PhotoPreprocessor.MAX_PANORAMA_LONG_EDGE)
        assertTrue(panoW.toLong() * panoH.toLong() <= PhotoPreprocessor.MAX_PIXELS + 10_000L)
        assertTrue(panoH >= 1400)
    }

    @Test
    fun detectMimeTypeRecognizesPngWebpAndJpegMagicBytes() {
        val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val webpHeader = byteArrayOf(0x52, 0x49, 0x46, 0x46, 0x00, 0x00, 0x00, 0x00, 0x57, 0x45, 0x42, 0x50)
        val jpegHeader = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())

        assertEquals(PhotoPreprocessor.MIME_PNG, PhotoPreprocessor.detectMimeType("image/jpeg", pngHeader))
        assertEquals(PhotoPreprocessor.MIME_WEBP, PhotoPreprocessor.detectMimeType(null, webpHeader))
        assertEquals(PhotoPreprocessor.MIME_JPEG, PhotoPreprocessor.detectMimeType("image/png", jpegHeader))
        assertEquals("image/heic", PhotoPreprocessor.detectMimeType("image/heic", byteArrayOf(0, 0, 0, 0)))
    }

    @Test
    fun decodeBucketAndSampleSizeStaySharpWithoutOverDecoding() {
        assertNull(AuthenticatedMediaLoader.normalizeDecodeBucket(null))
        assertNull(AuthenticatedMediaLoader.normalizeDecodeBucket(0))
        assertEquals(384, AuthenticatedMediaLoader.normalizeDecodeBucket(300))
        assertEquals(768, AuthenticatedMediaLoader.normalizeDecodeBucket(600))
        assertEquals(1280, AuthenticatedMediaLoader.normalizeDecodeBucket(1080))
        assertEquals(1600, AuthenticatedMediaLoader.normalizeDecodeBucket(1500))
        assertNull(AuthenticatedMediaLoader.normalizeDecodeBucket(2000))

        assertEquals(1, AuthenticatedMediaLoader.computeDecodeSampleSize(1200, 900, 1280))
        assertEquals(2, AuthenticatedMediaLoader.computeDecodeSampleSize(2560, 1920, 1280))
        assertEquals(4, AuthenticatedMediaLoader.computeDecodeSampleSize(2560, 1920, 384))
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
