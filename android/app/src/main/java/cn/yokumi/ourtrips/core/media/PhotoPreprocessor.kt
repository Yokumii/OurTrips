package cn.yokumi.ourtrips.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * 可注入的照片预处理接口：将 Android [Context] / [ContentResolver] 访问隔离在媒体层，
 * 避免 ViewModel 直接依赖 Android Framework，同时便于 JVM 单元测试注入替身。
 */
fun interface PhotoUploadPreparer {
    suspend fun prepare(uri: Uri): PreparedPhoto
}

/** 基于 [PhotoPreprocessor] 的默认实现，在 IO 调度器上执行单次流式读取、色彩管理解码与脱敏编码。 */
class AndroidPhotoUploadPreparer(private val appContext: Context, private val ioDispatcher: CoroutineDispatcher) :
    PhotoUploadPreparer {
    override suspend fun prepare(uri: Uri): PreparedPhoto = withContext(ioDispatcher) {
        PhotoPreprocessor.prepareFromUri(appContext, uri)
    }
}

/**
 * 上传前本地预处理产物：
 * - [mainBytes] / [mainMimeType]：方向已归一、色彩转换至 sRGB 并已剥离原始 EXIF/GPS 隐私信息的干净主图；
 * - [thumbBytes] / [thumbMimeType]：经渐进降采样生成的 480×480 方形缩略图（WebP）；
 * - [takenAtIso]、[latitude]、[longitude]：从原始 EXIF 中提取的拍摄时间与 WGS-84 坐标，仅用于客户端自动回填表单。
 */
data class PreparedPhoto(
    val mainBytes: ByteArray,
    val mainMimeType: String = PhotoPreprocessor.MIME_JPEG,
    val thumbBytes: ByteArray,
    val thumbMimeType: String = PhotoPreprocessor.MIME_WEBP,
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
            mainMimeType == other.mainMimeType &&
            thumbMimeType == other.thumbMimeType &&
            takenAtIso == other.takenAtIso &&
            latitude == other.latitude &&
            longitude == other.longitude &&
            mainBytes.contentEquals(other.mainBytes) &&
            thumbBytes.contentEquals(other.thumbBytes)
    }

    override fun hashCode(): Int {
        var result = mainBytes.contentHashCode()
        result = 31 * result + mainMimeType.hashCode()
        result = 31 * result + thumbBytes.contentHashCode()
        result = 31 * result + thumbMimeType.hashCode()
        result = 31 * result + width
        result = 31 * result + height
        result = 31 * result + (takenAtIso?.hashCode() ?: 0)
        result = 31 * result + (latitude?.hashCode() ?: 0)
        result = 31 * result + (longitude?.hashCode() ?: 0)
        return result
    }
}

/**
 * 照片上传预处理流水线：
 * 1. 单次读取 Content URI 至临时文件，避免对 SAF/云相册重复开流；
 * 2. 提取 EXIF 拍摄时间、GPS 与方向；
 * 3. API 28+ 通过 [ImageDecoder] 一次完成 EXIF 方向校正、sRGB 广色域映射与目标尺寸解码；
 *    API 24-27 通过 [BitmapFactory] 降采样后以单次矩阵变换合并旋转与缩放，降低内存峰值；
 * 4. 普通照片长边上限 2560px（JPEG 92），极端宽高比全景/长截图按总像素上限与 6144px 长边保护；
 *    PNG 截图保留无损 PNG（超 8MB 回退高质 WebP），透明图不压黑底；
 * 5. 渐进二分降采样生成锐利的 480×480 WebP 缩略图。
 */
object PhotoPreprocessor {
    const val MIME_JPEG = "image/jpeg"
    const val MIME_PNG = "image/png"
    const val MIME_WEBP = "image/webp"

    const val MAX_LONG_EDGE = 2560
    const val MAX_PANORAMA_LONG_EDGE = 6144
    const val MAX_PIXELS = 6_553_600L // 2560 × 2560 (~6.55 MP)
    const val PANORAMA_ASPECT_THRESHOLD = 2.5
    const val THUMB_SIDE = 480

    private const val MAIN_JPEG_QUALITY = 92
    private const val MAIN_WEBP_QUALITY = 90
    private const val THUMB_WEBP_QUALITY = 86
    private const val MAX_PNG_BYTES = 8 * 1024 * 1024
    private const val MAX_UPLOAD_BYTES = 14 * 1024 * 1024
    private const val MAX_THUMB_BYTES = 1_800_000
    private const val COPY_BUFFER_BYTES = 32 * 1024

    /** 从 Content URI 单次流式落地临时文件后执行预处理；应在后台 IO 线程调用。 */
    @Throws(IOException::class)
    fun prepareFromUri(context: Context, uri: Uri): PreparedPhoto {
        val resolver = context.contentResolver
        val resolverMime = resolver.getType(uri)?.lowercase(Locale.ROOT)
        val tempFile = File.createTempFile("ourtrips_upload_", ".tmp", context.cacheDir)
        try {
            val input = resolver.openInputStream(uri) ?: throw IOException("Unable to open image URI")
            input.use { src ->
                FileOutputStream(tempFile).use { dst ->
                    src.copyTo(dst, bufferSize = COPY_BUFFER_BYTES)
                }
            }
            if (tempFile.length() <= 0L) {
                throw IOException("Selected image is empty")
            }
            val metadata = extractExifFromFile(tempFile)
            val sourceMime = detectMimeType(
                declaredMime = resolverMime,
                headerBytes = readHeaderBytes(tempFile),
            )
            val mainBitmap = decodeMainBitmapFromFile(tempFile, metadata.orientation)
            return encodePreparedPhoto(
                mainBitmap = mainBitmap,
                sourceMime = sourceMime,
                metadata = metadata,
            )
        } finally {
            tempFile.delete()
        }
    }

    /** 对原始图片字节流执行 EXIF 提取、方向校正与隐私脱敏重编码。 */
    @Throws(IOException::class)
    fun prepare(rawBytes: ByteArray, sourceMimeHint: String? = null): PreparedPhoto {
        if (rawBytes.isEmpty()) throw IOException("Image bytes are empty")
        val metadata = extractExif(rawBytes)
        val sourceMime = detectMimeType(
            declaredMime = sourceMimeHint?.lowercase(Locale.ROOT),
            headerBytes = rawBytes.take(16).toByteArray(),
        )
        val mainBitmap = decodeMainBitmapFromBytes(rawBytes, metadata.orientation)
        return encodePreparedPhoto(
            mainBitmap = mainBitmap,
            sourceMime = sourceMime,
            metadata = metadata,
        )
    }

    /** 计算解码降采样倍率（2 的幂次），保证解码后长边仍 >= [targetLongEdge] 以保留清晰度。 */
    internal fun computeSampleSize(srcWidth: Int, srcHeight: Int, targetLongEdge: Int = MAX_LONG_EDGE): Int {
        if (srcWidth <= 0 || srcHeight <= 0 || targetLongEdge <= 0) return 1
        var sample = 1
        val longest = max(srcWidth, srcHeight)
        while (longest / (sample * 2) >= targetLongEdge) {
            sample *= 2
        }
        return sample
    }

    /**
     * 计算等比缩放后的目标宽高（绝不放大原图）：
     * - 普通比例图（宽高比 <= 2.5）：长边不超过 [maxLongEdge]（默认 2560px）；
     * - 极端宽高比全景图/长截图（宽高比 > 2.5）：按总像素上限 [maxPixels]（约 6.55MP）与
     *   长边上限 [maxPanoramaLongEdge]（6144px）共同约束，避免短边被压到不可读。
     */
    internal fun computeTargetDimensions(
        srcWidth: Int,
        srcHeight: Int,
        maxLongEdge: Int = MAX_LONG_EDGE,
        maxPixels: Long = MAX_PIXELS,
        maxPanoramaLongEdge: Int = MAX_PANORAMA_LONG_EDGE,
    ): Pair<Int, Int> {
        if (srcWidth <= 0 || srcHeight <= 0) return 1 to 1
        val longest = max(srcWidth, srcHeight)
        val shortest = min(srcWidth, srcHeight)
        val aspect = longest.toDouble() / shortest.toDouble()

        val scale = if (aspect > PANORAMA_ASPECT_THRESHOLD) {
            val pixelCount = srcWidth.toLong() * srcHeight.toLong()
            val scaleByPixels = if (pixelCount > maxPixels) {
                sqrt(maxPixels.toDouble() / pixelCount.toDouble())
            } else {
                1.0
            }
            val scaleByEdge = if (longest > maxPanoramaLongEdge) {
                maxPanoramaLongEdge.toDouble() / longest.toDouble()
            } else {
                1.0
            }
            min(1.0, min(scaleByPixels, scaleByEdge))
        } else {
            if (longest > maxLongEdge) {
                maxLongEdge.toDouble() / longest.toDouble()
            } else {
                1.0
            }
        }

        if (scale >= 1.0) return srcWidth to srcHeight
        val width = max(1, (srcWidth * scale).roundToInt())
        val height = max(1, (srcHeight * scale).roundToInt())
        return width to height
    }

    /** 根据文件头魔数与声明 MIME 识别图片类型（用于保留 PNG 截图清晰度与透明通道）。 */
    internal fun detectMimeType(declaredMime: String?, headerBytes: ByteArray): String {
        val byMagic = when {
            headerBytes.size >= 8 &&
                headerBytes[0] == 0x89.toByte() &&
                headerBytes[1] == 0x50.toByte() &&
                headerBytes[2] == 0x4E.toByte() &&
                headerBytes[3] == 0x47.toByte() -> MIME_PNG

            headerBytes.size >= 12 &&
                headerBytes[0] == 0x52.toByte() &&
                headerBytes[1] == 0x49.toByte() &&
                headerBytes[2] == 0x46.toByte() &&
                headerBytes[3] == 0x46.toByte() &&
                headerBytes[8] == 0x57.toByte() &&
                headerBytes[9] == 0x45.toByte() &&
                headerBytes[10] == 0x42.toByte() &&
                headerBytes[11] == 0x50.toByte() -> MIME_WEBP

            headerBytes.size >= 3 &&
                headerBytes[0] == 0xFF.toByte() &&
                headerBytes[1] == 0xD8.toByte() &&
                headerBytes[2] == 0xFF.toByte() -> MIME_JPEG

            else -> null
        }
        return byMagic ?: declaredMime?.takeIf { it.isNotBlank() } ?: MIME_JPEG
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

    private data class EncodedImage(val bytes: ByteArray, val mimeType: String)

    @Throws(IOException::class)
    private fun decodeMainBitmapFromFile(file: File, orientation: Int): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decoded = runCatching {
                decodeWithImageDecoder(ImageDecoder.createSource(file))
            }.getOrNull()
            if (decoded != null) return decoded
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IOException("Unable to decode image bounds")
        }
        val (targetW, targetH) = computeTargetDimensionsForOrientedBounds(
            rawWidth = bounds.outWidth,
            rawHeight = bounds.outHeight,
            orientation = orientation,
        )
        val decodeOptions = createBitmapFactoryOptions(
            srcWidth = bounds.outWidth,
            srcHeight = bounds.outHeight,
            targetLongEdge = max(targetW, targetH),
        )
        val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
            ?: throw IOException("Unable to decode image bitmap")
        return transformToTargetBitmap(
            decoded = decoded,
            orientation = orientation,
            targetW = targetW,
            targetH = targetH,
        )
    }

    @Throws(IOException::class)
    private fun decodeMainBitmapFromBytes(rawBytes: ByteArray, orientation: Int): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decoded = runCatching {
                decodeWithImageDecoder(ImageDecoder.createSource(ByteBuffer.wrap(rawBytes)))
            }.getOrNull()
            if (decoded != null) return decoded
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IOException("Unable to decode image bounds")
        }
        val (targetW, targetH) = computeTargetDimensionsForOrientedBounds(
            rawWidth = bounds.outWidth,
            rawHeight = bounds.outHeight,
            orientation = orientation,
        )
        val decodeOptions = createBitmapFactoryOptions(
            srcWidth = bounds.outWidth,
            srcHeight = bounds.outHeight,
            targetLongEdge = max(targetW, targetH),
        )
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOptions)
            ?: throw IOException("Unable to decode image bitmap")
        return transformToTargetBitmap(
            decoded = decoded,
            orientation = orientation,
            targetW = targetW,
            targetH = targetH,
        )
    }

    @Throws(IOException::class)
    private fun decodeWithImageDecoder(source: ImageDecoder.Source): Bitmap {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            throw IOException("ImageDecoder requires API 28+")
        }
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            val srcW = info.size.width
            val srcH = info.size.height
            val (targetW, targetH) = computeTargetDimensions(srcW, srcH)
            if (targetW != srcW || targetH != srcH) {
                decoder.setTargetSize(targetW, targetH)
            }
        }
    }

    private fun createBitmapFactoryOptions(srcWidth: Int, srcHeight: Int, targetLongEdge: Int): BitmapFactory.Options =
        BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(srcWidth, srcHeight, targetLongEdge)
            inPreferredConfig = Bitmap.Config.ARGB_8888
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
            }
        }

    private fun computeTargetDimensionsForOrientedBounds(
        rawWidth: Int,
        rawHeight: Int,
        orientation: Int,
    ): Pair<Int, Int> {
        val swapsAxes = orientationSwapsAxes(orientation)
        val uprightW = if (swapsAxes) rawHeight else rawWidth
        val uprightH = if (swapsAxes) rawWidth else rawHeight
        return computeTargetDimensions(uprightW, uprightH)
    }

    /** 将方向校正与等比缩放合并为单次矩阵绘制，避免先复制旋转整张大图造成双倍内存峰值。 */
    private fun transformToTargetBitmap(decoded: Bitmap, orientation: Int, targetW: Int, targetH: Int): Bitmap {
        val isIdentityOrientation = orientation == ExifInterface.ORIENTATION_NORMAL ||
            orientation == ExifInterface.ORIENTATION_UNDEFINED
        if (isIdentityOrientation && decoded.width == targetW && decoded.height == targetH) {
            return decoded
        }

        val swapsAxes = orientationSwapsAxes(orientation)
        val uprightW = if (swapsAxes) decoded.height else decoded.width
        val uprightH = if (swapsAxes) decoded.width else decoded.height

        val matrix = Matrix().apply {
            postTranslate(-decoded.width / 2f, -decoded.height / 2f)
            when (orientation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)

                ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)

                ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)

                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    postRotate(90f)
                    postScale(-1f, 1f)
                }

                ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)

                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    postRotate(-90f)
                    postScale(-1f, 1f)
                }

                ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
            }
            postScale(targetW.toFloat() / uprightW.toFloat(), targetH.toFloat() / uprightH.toFloat())
            postTranslate(targetW / 2f, targetH / 2f)
        }

        val output = createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(decoded, matrix, paint)
        if (!decoded.isRecycled) decoded.recycle()
        return output
    }

    @Throws(IOException::class)
    private fun encodePreparedPhoto(mainBitmap: Bitmap, sourceMime: String, metadata: ExtractedExif): PreparedPhoto {
        var thumbBitmap: Bitmap? = null
        try {
            val outWidth = mainBitmap.width
            val outHeight = mainBitmap.height
            val mainEncoded = encodeMain(mainBitmap, sourceMime)
            thumbBitmap = renderSquareThumbnail(mainBitmap, THUMB_SIDE)
            val thumbEncoded = encodeThumb(thumbBitmap)

            return PreparedPhoto(
                mainBytes = mainEncoded.bytes,
                mainMimeType = mainEncoded.mimeType,
                thumbBytes = thumbEncoded.bytes,
                thumbMimeType = thumbEncoded.mimeType,
                width = outWidth,
                height = outHeight,
                takenAtIso = metadata.takenAtIso,
                latitude = metadata.latitude,
                longitude = metadata.longitude,
            )
        } finally {
            if (thumbBitmap != null && !thumbBitmap.isRecycled) thumbBitmap.recycle()
            if (!mainBitmap.isRecycled) mainBitmap.recycle()
        }
    }

    @Throws(IOException::class)
    private fun encodeMain(bitmap: Bitmap, sourceMime: String): EncodedImage {
        val isPng = sourceMime == MIME_PNG
        val preserveAlpha = isPng || (sourceMime != MIME_JPEG && hasNonOpaquePixel(bitmap))

        if (isPng) {
            val pngBytes = compressBitmap(bitmap, Bitmap.CompressFormat.PNG, 100)
            if (pngBytes.size <= MAX_PNG_BYTES) {
                return EncodedImage(pngBytes, MIME_PNG)
            }
            return encodeWebpWithinBudget(bitmap, MAIN_WEBP_QUALITY, MAX_UPLOAD_BYTES)
        }

        if (preserveAlpha) {
            return encodeWebpWithinBudget(bitmap, MAIN_WEBP_QUALITY, MAX_UPLOAD_BYTES)
        }

        return encodeJpegWithinBudget(bitmap, MAIN_JPEG_QUALITY, MAX_UPLOAD_BYTES)
    }

    @Throws(IOException::class)
    private fun encodeThumb(bitmap: Bitmap): EncodedImage =
        encodeWebpWithinBudget(bitmap, THUMB_WEBP_QUALITY, MAX_THUMB_BYTES)

    @Throws(IOException::class)
    private fun encodeJpegWithinBudget(bitmap: Bitmap, startQuality: Int, maxBytes: Int): EncodedImage {
        val opaque = flattenIfHasAlpha(bitmap)
        try {
            val qualities = intArrayOf(startQuality, 88, 82, 75)
            var lastBytes = ByteArray(0)
            for (q in qualities) {
                val bytes = compressBitmap(opaque, Bitmap.CompressFormat.JPEG, q)
                lastBytes = bytes
                if (bytes.size <= maxBytes) {
                    return EncodedImage(bytes, MIME_JPEG)
                }
            }
            return EncodedImage(lastBytes, MIME_JPEG)
        } finally {
            if (opaque !== bitmap && !opaque.isRecycled) opaque.recycle()
        }
    }

    @Throws(IOException::class)
    private fun encodeWebpWithinBudget(bitmap: Bitmap, startQuality: Int, maxBytes: Int): EncodedImage {
        val format = webpLossyFormat()
        val qualities = intArrayOf(startQuality, 84, 78, 70)
        var lastBytes = ByteArray(0)
        for (q in qualities) {
            val bytes = compressBitmap(bitmap, format, q)
            lastBytes = bytes
            if (bytes.size <= maxBytes) {
                return EncodedImage(bytes, MIME_WEBP)
            }
        }
        return EncodedImage(lastBytes, MIME_WEBP)
    }

    /** 居中裁切正方形并按每步 <= 2x 渐进二分降采样，避免从 2560px 一步缩至 480px 产生锯齿和混叠发糊。 */
    private fun renderSquareThumbnail(source: Bitmap, side: Int): Bitmap {
        val minEdge = min(source.width, source.height)
        val left = (source.width - minEdge) / 2
        val top = (source.height - minEdge) / 2
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        // 先将居中正方形裁切并缩至首个 <= minEdge/2 的中间尺寸（每步缩幅不超过 2 倍）。
        var currentSide = minEdge
        var currentBitmap: Bitmap = source
        var ownsCurrent = false
        var srcRect = Rect(left, top, left + minEdge, top + minEdge)

        while (currentSide > side * 2) {
            val nextSide = max(side, currentSide / 2)
            val nextBitmap = createBitmap(nextSide, nextSide, Bitmap.Config.ARGB_8888)
            Canvas(nextBitmap).drawBitmap(currentBitmap, srcRect, Rect(0, 0, nextSide, nextSide), paint)
            if (ownsCurrent && !currentBitmap.isRecycled) {
                currentBitmap.recycle()
            }
            currentBitmap = nextBitmap
            ownsCurrent = true
            currentSide = nextSide
            srcRect = Rect(0, 0, currentSide, currentSide)
        }

        val output = createBitmap(side, side, Bitmap.Config.ARGB_8888)
        Canvas(output).drawBitmap(currentBitmap, srcRect, Rect(0, 0, side, side), paint)
        if (ownsCurrent && !currentBitmap.isRecycled) {
            currentBitmap.recycle()
        }
        return output
    }

    private fun flattenIfHasAlpha(bitmap: Bitmap): Bitmap {
        if (!bitmap.hasAlpha() || !hasNonOpaquePixel(bitmap)) return bitmap
        val flattened = createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(flattened)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(bitmap, 0f, 0f, null)
        return flattened
    }

    private fun hasNonOpaquePixel(bitmap: Bitmap): Boolean {
        if (!bitmap.hasAlpha()) return false
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return false
        val stepX = max(1, w / 32)
        val stepY = max(1, h / 32)
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                if (Color.alpha(bitmap[x, y]) < 255) return true
                x += stepX
            }
            y += stepY
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun webpLossyFormat(): Bitmap.CompressFormat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Bitmap.CompressFormat.WEBP_LOSSY
    } else {
        Bitmap.CompressFormat.WEBP
    }

    @Throws(IOException::class)
    private fun compressBitmap(bitmap: Bitmap, format: Bitmap.CompressFormat, quality: Int): ByteArray {
        val stream = ByteArrayOutputStream()
        if (!bitmap.compress(format, quality, stream)) {
            throw IOException("Image compression failed ($format)")
        }
        return stream.toByteArray()
    }

    private fun orientationSwapsAxes(orientation: Int): Boolean = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
        orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
        orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
        orientation == ExifInterface.ORIENTATION_TRANSVERSE

    private fun readHeaderBytes(file: File): ByteArray {
        val buf = ByteArray(16)
        val read = file.inputStream().use { it.read(buf) }
        return if (read > 0) buf.copyOf(read) else ByteArray(0)
    }

    private fun extractExif(rawBytes: ByteArray): ExtractedExif = extractExifFromStream(ByteArrayInputStream(rawBytes))

    private fun extractExifFromFile(file: File): ExtractedExif = try {
        parseExifInterface(ExifInterface(file))
    } catch (_: Exception) {
        emptyExif()
    }

    private fun extractExifFromStream(stream: InputStream): ExtractedExif = try {
        parseExifInterface(ExifInterface(stream))
    } catch (_: Exception) {
        emptyExif()
    }

    private fun parseExifInterface(exif: ExifInterface): ExtractedExif {
        val rawDate = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
            ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
        val rawOffset = exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL)
            ?: exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED)
        val takenAtIso = rawDate?.let { convertExifDateToIso(it, rawOffset) }
        val latLong = exif.latLong
        val validCoords = validateLatLng(latLong?.getOrNull(0), latLong?.getOrNull(1))
        val orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        return ExtractedExif(
            takenAtIso = takenAtIso,
            latitude = validCoords?.first,
            longitude = validCoords?.second,
            orientation = orientation,
        )
    }

    private fun emptyExif(): ExtractedExif = ExtractedExif(
        takenAtIso = null,
        latitude = null,
        longitude = null,
        orientation = ExifInterface.ORIENTATION_NORMAL,
    )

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
