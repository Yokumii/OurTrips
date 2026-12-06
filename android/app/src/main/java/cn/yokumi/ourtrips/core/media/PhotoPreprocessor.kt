package cn.yokumi.ourtrips.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * 可注入的照片预处理接口：将 Android [Context] / [ContentResolver] 访问隔离在媒体层，
 * 避免 ViewModel 直接依赖 Android Framework，同时便于 JVM 单元测试注入替身。
 */
fun interface PhotoUploadPreparer {
    suspend fun prepare(uri: Uri): PreparedPhoto
}

/** 基于 [PhotoPreprocessor] 的默认实现，在 IO 调度器上执行流式降采样与脱敏编码。 */
class AndroidPhotoUploadPreparer(private val appContext: Context, private val ioDispatcher: CoroutineDispatcher) :
    PhotoUploadPreparer {
    override suspend fun prepare(uri: Uri): PreparedPhoto = withContext(ioDispatcher) {
        PhotoPreprocessor.prepareFromUri(appContext, uri)
    }
}

/**
 * 上传前本地预处理产物：
 * - [mainJpeg]：长边 <= 2048px、方向已归一化的干净 JPEG（通过重编码彻底去除原始 EXIF/GPS 隐私信息）；
 * - [thumbJpeg]：居中裁切的 480×480 JPEG 缩略图；
 * - [takenAtIso]、[latitude]、[longitude]：从原始 EXIF 中提取的拍摄时间与 WGS-84 坐标，仅用于客户端自动回填表单。
 */
data class PreparedPhoto(
    val mainJpeg: ByteArray,
    val thumbJpeg: ByteArray,
    val width: Int,
    val height: Int,
    val takenAtIso: String?,
    val latitude: Double?,
    val longitude: Double?,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PreparedPhoto) return false
        return width == other.width &&
            height == other.height &&
            takenAtIso == other.takenAtIso &&
            latitude == other.latitude &&
            longitude == other.longitude &&
            mainJpeg.contentEquals(other.mainJpeg) &&
            thumbJpeg.contentEquals(other.thumbJpeg)
    }

    override fun hashCode(): Int {
        var result = mainJpeg.contentHashCode()
        result = 31 * result + thumbJpeg.contentHashCode()
        result = 31 * result + width
        result = 31 * result + height
        result = 31 * result + (takenAtIso?.hashCode() ?: 0)
        result = 31 * result + (latitude?.hashCode() ?: 0)
        result = 31 * result + (longitude?.hashCode() ?: 0)
        return result
    }
}

/**
 * 照片上传预处理流水线（对齐 iOS `PhotoPreprocessor`）：
 * 读取 EXIF 拍摄时间、GPS 与方向 -> 降采样解码 -> 旋转翻转归一 -> 重编码主图与方形缩略图（脱敏）。
 */
object PhotoPreprocessor {
    const val MAX_LONG_EDGE = 2048
    const val THUMB_SIDE = 480
    private const val MAIN_JPEG_QUALITY = 85
    private const val THUMB_JPEG_QUALITY = 82

    /** 从 Content URI 流式读取 EXIF 并降采样解码预处理；避免整张原图常驻堆内存，应在后台 IO 线程调用。 */
    @Throws(IOException::class)
    fun prepareFromUri(context: Context, uri: Uri): PreparedPhoto {
        val resolver = context.contentResolver
        val metadata = resolver.openInputStream(uri)?.use(::extractExifFromStream)
            ?: throw IOException("Unable to open image URI")

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = resolver.openInputStream(uri) ?: throw IOException("Unable to open image URI")
        boundsStream.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IOException("Unable to decode image bounds")
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, MAX_LONG_EDGE)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: throw IOException("Unable to decode image bitmap")

        return processDecodedBitmap(decoded, metadata)
    }

    /** 对原始图片字节流执行 EXIF 提取、方向校正与隐私脱敏重编码。 */
    @Throws(IOException::class)
    fun prepare(rawBytes: ByteArray): PreparedPhoto {
        val metadata = extractExif(rawBytes)

        // 1. 先探测尺寸，避免超高像素原图直接全尺寸解码导致 OOM。
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IOException("Unable to decode image bounds")
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, MAX_LONG_EDGE)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOptions)
            ?: throw IOException("Unable to decode image bitmap")

        return processDecodedBitmap(decoded, metadata)
    }

    @Throws(IOException::class)
    private fun processDecodedBitmap(decoded: Bitmap, metadata: ExtractedExif): PreparedPhoto {
        var upright: Bitmap? = null
        var mainBitmap: Bitmap? = null
        var thumbBitmap: Bitmap? = null
        try {
            upright = applyExifOrientation(decoded, metadata.orientation)
            if (upright !== decoded && !decoded.isRecycled) decoded.recycle()

            val (targetW, targetH) = computeTargetDimensions(upright.width, upright.height, MAX_LONG_EDGE)
            mainBitmap = if (upright.width != targetW || upright.height != targetH) {
                upright.scale(targetW, targetH).also { scaled ->
                    if (scaled !== upright && !upright.isRecycled) upright.recycle()
                }
            } else {
                upright
            }

            val mainJpeg = encodeJpeg(mainBitmap, MAIN_JPEG_QUALITY)
            thumbBitmap = renderSquareThumbnail(mainBitmap, THUMB_SIDE)
            val thumbJpeg = encodeJpeg(thumbBitmap, THUMB_JPEG_QUALITY)
            val outWidth = mainBitmap.width
            val outHeight = mainBitmap.height

            return PreparedPhoto(
                mainJpeg = mainJpeg,
                thumbJpeg = thumbJpeg,
                width = outWidth,
                height = outHeight,
                takenAtIso = metadata.takenAtIso,
                latitude = metadata.latitude,
                longitude = metadata.longitude,
            )
        } finally {
            if (thumbBitmap != null && !thumbBitmap.isRecycled) thumbBitmap.recycle()
            if (mainBitmap != null && !mainBitmap.isRecycled) mainBitmap.recycle()
            if (upright != null && !upright.isRecycled) upright.recycle()
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    /** 计算解码降采样倍率（2 的幂次），保证解码后长边仍 >= [maxLongEdge] 以保留清晰度。 */
    internal fun computeSampleSize(srcWidth: Int, srcHeight: Int, maxLongEdge: Int = MAX_LONG_EDGE): Int {
        if (srcWidth <= 0 || srcHeight <= 0 || maxLongEdge <= 0) return 1
        var sample = 1
        val longest = max(srcWidth, srcHeight)
        while (longest / (sample * 2) >= maxLongEdge) {
            sample *= 2
        }
        return sample
    }

    /** 计算等比缩放后的目标宽高（长边不超过 [maxLongEdge]）。 */
    internal fun computeTargetDimensions(
        srcWidth: Int,
        srcHeight: Int,
        maxLongEdge: Int = MAX_LONG_EDGE,
    ): Pair<Int, Int> {
        if (srcWidth <= 0 || srcHeight <= 0) return 1 to 1
        val longest = max(srcWidth, srcHeight)
        if (longest <= maxLongEdge) return srcWidth to srcHeight
        val scale = maxLongEdge.toDouble() / longest.toDouble()
        val width = max(1, (srcWidth * scale).roundToInt())
        val height = max(1, (srcHeight * scale).roundToInt())
        return width to height
    }

    /** 将 EXIF `yyyy:MM:dd HH:mm:ss` 与可选时区偏移转换为 ISO-8601 字符串。 */
    internal fun convertExifDateToIso(
        exifString: String,
        explicitOffset: String?,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String? {
        val parts = exifString.trim().split(Regex("\\s+"))
        if (parts.size < 2) return null
        val datePart = parts[0].replace(':', '-')
        val rawTime = parts[1].take(8)
        if (datePart.length != 10 || rawTime.length < 5) return null
        val timePart = if (rawTime.length == 5) "$rawTime:00" else rawTime
        val cleanedOffset = explicitOffset?.trim()
        val offset = when {
            cleanedOffset == "Z" || cleanedOffset == "z" -> "+00:00"
            cleanedOffset != null && cleanedOffset.length >= 5 -> cleanedOffset
            else -> formatTimeZoneOffset(timeZone, datePart, timePart)
        }
        return "${datePart}T$timePart$offset"
    }

    /** 校验 EXIF GPS 坐标合法性，过滤越界与 `(0, 0)` 空岛默认值。 */
    internal fun validateLatLng(latitude: Double?, longitude: Double?): Pair<Double, Double>? {
        if (latitude == null || longitude == null) return null
        if (latitude.isNaN() || longitude.isNaN()) return null
        if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
        if (abs(latitude) < 1e-6 && abs(longitude) < 1e-6) return null
        return latitude to longitude
    }

    private data class ExtractedExif(
        val takenAtIso: String?,
        val latitude: Double?,
        val longitude: Double?,
        val orientation: Int,
    )

    private fun extractExif(rawBytes: ByteArray): ExtractedExif = extractExifFromStream(ByteArrayInputStream(rawBytes))

    private fun extractExifFromStream(stream: InputStream): ExtractedExif = try {
        val exif = ExifInterface(stream)
        val rawDate = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
            ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
        val rawOffset = exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL)
            ?: exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED)
        val takenAtIso = rawDate?.let { convertExifDateToIso(it, rawOffset) }
        val latLong = exif.latLong
        val validCoords = validateLatLng(latLong?.getOrNull(0), latLong?.getOrNull(1))
        val orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        ExtractedExif(
            takenAtIso = takenAtIso,
            latitude = validCoords?.first,
            longitude = validCoords?.second,
            orientation = orientation,
        )
    } catch (_: Exception) {
        ExtractedExif(
            takenAtIso = null,
            latitude = null,
            longitude = null,
            orientation = ExifInterface.ORIENTATION_NORMAL,
        )
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)

            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)

            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)

            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)

            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)

            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun renderSquareThumbnail(source: Bitmap, side: Int): Bitmap {
        val minEdge = min(source.width, source.height)
        val left = (source.width - minEdge) / 2
        val top = (source.height - minEdge) / 2
        val srcRect = Rect(left, top, left + minEdge, top + minEdge)
        val dstRect = Rect(0, 0, side, side)
        val output = createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, srcRect, dstRect, paint)
        return output
    }

    private fun encodeJpeg(bitmap: Bitmap, quality: Int): ByteArray {
        val stream = ByteArrayOutputStream()
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)) {
            throw IOException("JPEG compression failed")
        }
        return stream.toByteArray()
    }

    private fun formatTimeZoneOffset(timeZone: TimeZone, datePart: String, timePart: String): String {
        val dateNums = datePart.split("-").mapNotNull { it.toIntOrNull() }
        val timeNums = timePart.split(":").mapNotNull { it.toIntOrNull() }
        val referenceMillis = if (dateNums.size == 3 && timeNums.size >= 2) {
            Calendar.getInstance(timeZone).apply {
                clear()
                set(
                    dateNums[0],
                    (dateNums[1] - 1).coerceIn(0, 11),
                    dateNums[2].coerceIn(1, 31),
                    timeNums[0].coerceIn(0, 23),
                    timeNums[1].coerceIn(0, 59),
                    timeNums.getOrElse(2) { 0 }.coerceIn(0, 59),
                )
            }.timeInMillis
        } else {
            System.currentTimeMillis()
        }
        val offsetMillis = timeZone.getOffset(referenceMillis)
        val sign = if (offsetMillis >= 0) "+" else "-"
        val totalMinutes = abs(offsetMillis) / 60_000
        return String.format(Locale.ROOT, "%s%02d:%02d", sign, totalMinutes / 60, totalMinutes % 60)
    }
}
