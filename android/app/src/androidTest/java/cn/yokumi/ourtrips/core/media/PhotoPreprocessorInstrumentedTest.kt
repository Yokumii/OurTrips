package cn.yokumi.ourtrips.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 在真实 Android ImageDecoder / BitmapFactory + ExifInterface 运行时下验证降采样、方向校正、格式保真与脱敏。 */
@RunWith(AndroidJUnit4::class)
class PhotoPreprocessorInstrumentedTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun encodeSampleJpeg(width: Int, height: Int): ByteArray {
        val bitmap = createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(42, 128, 210))
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    private fun encodeTransparentPng(width: Int, height: Int): ByteArray {
        val bitmap = createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.TRANSPARENT)
        bitmap.setPixel(width / 2, height / 2, Color.argb(255, 220, 60, 40))
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    @Test
    fun downscalesOversizedImageAndGeneratesSquareWebpThumbnail() {
        val raw = encodeSampleJpeg(width = 4000, height = 2000)

        val prepared = PhotoPreprocessor.prepare(raw)

        assertEquals(PhotoPreprocessor.MAX_LONG_EDGE, prepared.width)
        assertEquals(PhotoPreprocessor.MAX_LONG_EDGE / 2, prepared.height)
        assertEquals(PhotoPreprocessor.MIME_JPEG, prepared.mainMimeType)
        assertEquals(PhotoPreprocessor.MIME_WEBP, prepared.thumbMimeType)

        val thumbBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(prepared.thumbBytes, 0, prepared.thumbBytes.size, thumbBounds)
        assertEquals(PhotoPreprocessor.THUMB_SIDE, thumbBounds.outWidth)
        assertEquals(PhotoPreprocessor.THUMB_SIDE, thumbBounds.outHeight)
    }

    @Test
    fun preservesLosslessPngAndTransparencyForPngScreenshots() {
        val raw = encodeTransparentPng(width = 600, height = 400)

        val prepared = PhotoPreprocessor.prepare(raw)

        assertEquals(600, prepared.width)
        assertEquals(400, prepared.height)
        assertEquals(PhotoPreprocessor.MIME_PNG, prepared.mainMimeType)
        val decoded = BitmapFactory.decodeByteArray(prepared.mainBytes, 0, prepared.mainBytes.size)
        assertNotNull(decoded)
        assertEquals(0, Color.alpha(decoded!!.getPixel(0, 0)))
        decoded.recycle()
    }

    @Test
    fun extractsExifMetadataAppliesRotationAndStripsPrivacyTagsFromOutput() {
        val file = File(context.cacheDir, "exif-rotate-sample.jpg")
        file.delete()
        FileOutputStream(file).use { it.write(encodeSampleJpeg(width = 800, height = 400)) }

        ExifInterface(file.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2026:05:01 14:30:00")
            setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, "+08:00")
            setLatLong(30.2741, 120.1551)
            saveAttributes()
        }

        val prepared = PhotoPreprocessor.prepareFromUri(context, Uri.fromFile(file))

        // 原始 800x400 经 90 度旋转后应变为竖图 400x800。
        assertEquals(400, prepared.width)
        assertEquals(800, prepared.height)
        assertEquals("2026-05-01T14:30:00+08:00", prepared.takenAtIso)
        assertNotNull(prepared.latitude)
        assertNotNull(prepared.longitude)
        assertEquals(30.2741, prepared.latitude!!, 0.001)
        assertEquals(120.1551, prepared.longitude!!, 0.001)

        // 重编码后的主图应已彻底脱敏，不含原始 GPS 信息。
        val outputExif = ExifInterface(ByteArrayInputStream(prepared.mainBytes))
        assertNull(outputExif.latLong)
        assertTrue(prepared.mainBytes.isNotEmpty())
        file.delete()
    }
}
