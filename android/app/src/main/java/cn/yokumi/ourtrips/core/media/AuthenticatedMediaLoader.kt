package cn.yokumi.ourtrips.core.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.collection.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import cn.yokumi.ourtrips.core.common.DefaultDispatcher
import cn.yokumi.ourtrips.core.common.IoDispatcher
import cn.yokumi.ourtrips.core.model.MediaDTO
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpHeaders
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

/** 已落盘的原始媒体文件及其识别出的 MIME 类型（用于灯箱零二次压缩分享导出）。 */
data class CachedMediaFile(val file: File, val mimeType: String?)

/** 上传成功后将本地已编码字节直接写入媒体缓存的可注入接口（便于 JVM 单测替换）。 */
fun interface MediaCacheSeeder {
    suspend fun seed(media: MediaDTO, prepared: PreparedPhoto)
}

/** 基于 [AuthenticatedMediaLoader] 的上传缓存预热器：缩略图热写内存+磁盘，主图写入磁盘缓存。 */
class AuthenticatedMediaCacheSeeder(private val loader: AuthenticatedMediaLoader) : MediaCacheSeeder {
    override suspend fun seed(media: MediaDTO, prepared: PreparedPhoto) {
        loader.seedCache(
            path = media.thumbUrl,
            bytes = prepared.thumbBytes,
            mimeTypeHint = prepared.thumbMimeType,
            warmMemory = true,
        )
        loader.seedCache(
            path = media.url,
            bytes = prepared.mainBytes,
            mimeTypeHint = prepared.mainMimeType,
            warmMemory = false,
        )
    }
}

/**
 * 带认证的媒体加载器，移植自 iOS 的 AuthenticatedImageLoader 并增强 Android 端内存与画质表现：
 * - 三级缓存（内存 LruCache → 磁盘原始字节 → 网络），按 `(origin, userId, spaceSlug)` 严格隔离；
 * - 支持按目标控件像素上限分档降采样解码（同一路径仅下载/落盘一份原图，避免大列表撑爆内存）；
 * - 支持上传后本地缓存预热（`seedCache`）与零二次压缩原文件读取（`loadCachedFile`）；
 * - 401 时仅在"发出去的令牌仍是当前令牌"时通知会话层。
 */
@Singleton
class AuthenticatedMediaLoader @Inject constructor(
    @param:MediaCacheDirectory private val baseDirectory: File,
    private val client: HttpClient,
    @param:IoDispatcher private val io: CoroutineDispatcher,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher = io,
) {
    companion object {
        /** 内存位图缓存上限：90 MiB（以 KiB 计），对齐 iOS 的 totalCostLimit。 */
        private const val MAX_MEMORY_CACHE_KIB = 90 * 1024
        private const val MIN_MEMORY_CACHE_KIB = 1024

        /** 按需降采样分档上限（px），合并相近控件尺寸避免内存缓存碎片化。 */
        private val DECODE_BUCKETS = intArrayOf(384, 768, 1280, 1600)

        /** 将任意请求像素上限规整到固定档位；超过最高档或未指定时返回 null（解码全尺寸）。 */
        internal fun normalizeDecodeBucket(maxDimensionPx: Int?): Int? {
            if (maxDimensionPx == null || maxDimensionPx <= 0) return null
            return DECODE_BUCKETS.firstOrNull { it >= maxDimensionPx }
        }

        /** 计算 2 的幂次降采样倍率，保证解码后长边仍 >= [maxDimensionPx] 以维持高分屏清晰度。 */
        internal fun computeDecodeSampleSize(srcWidth: Int, srcHeight: Int, maxDimensionPx: Int): Int {
            if (srcWidth <= 0 || srcHeight <= 0 || maxDimensionPx <= 0) return 1
            var sample = 1
            val longest = maxOf(srcWidth, srcHeight)
            while (longest / (sample * 2) >= maxDimensionPx) {
                sample *= 2
            }
            return sample
        }
    }

    /** 内存缓存：键为 `origin|userId|spaceSlug|path`（附可选降采样档位或 SVG 密度后缀），按位图实际 KiB 计费。 */
    private val memoryImages = object : LruCache<String, ImageBitmap>(computeMemoryCacheKiB()) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            (value.asAndroidBitmap().allocationByteCount / 1024).coerceAtLeast(1)
    }

    private val memorySvgs = HashMap<String, String>()
    private val downloadScope = CoroutineScope(SupervisorJob() + io)
    private val inFlightLock = Any()
    private val inFlight = HashMap<String, Deferred<StoredMedia?>>()

    @Volatile
    private var origin: String = ""

    @Volatile
    private var userId: String = "anon"

    @Volatile
    private var spaceSlug: String = "default"

    @Volatile
    private var bearerToken: String? = null

    @Volatile
    private var unauthorizedHandler: (suspend () -> Unit)? = null

    fun setUnauthorizedHandler(handler: (suspend () -> Unit)?) {
        unauthorizedHandler = handler
    }

    fun setToken(token: String?) {
        bearerToken = token?.takeIf { it.isNotEmpty() }
    }

    /** 更新媒体命名空间；来源变化时清空内存缓存（磁盘按命名空间目录天然隔离）。 */
    fun setNamespace(origin: String, userId: String, spaceSlug: String) {
        val changed = this.origin != origin || this.userId != userId || this.spaceSlug != spaceSlug
        this.origin = origin
        this.userId = userId
        this.spaceSlug = spaceSlug
        if (changed) {
            cancelAllInFlight()
            synchronized(memorySvgs) { memorySvgs.clear() }
            memoryImages.evictAll()
        }
    }

    /** 清除内存缓存与磁盘命名空间；[spaceSlug] 为空时清理整个用户的目录。 */
    fun clearNamespace(origin: String, userId: String, spaceSlug: String? = null) {
        cancelAllInFlight()
        synchronized(memorySvgs) { memorySvgs.clear() }
        memoryImages.evictAll()
        val dir = if (spaceSlug != null) {
            namespaceDirectory(origin = origin, userId = userId, spaceSlug = spaceSlug)
        } else {
            userDirectory(origin = origin, userId = userId)
        }
        runCatching { dir.deleteRecursively() }
    }

    /** 清空全部媒体缓存（登出时使用）。 */
    fun clearAll() {
        cancelAllInFlight()
        synchronized(memorySvgs) { memorySvgs.clear() }
        memoryImages.evictAll()
        runCatching { baseDirectory.deleteRecursively() }
    }

    /**
     * 同步读取内存缓存中的已解码位图：
     * 若全尺寸图已在内存中则直接复用；否则按 [maxDimensionPx] 命中对应降采样档位或同密度 SVG 光栅图。
     */
    fun cachedBitmap(path: String, density: Float, maxDimensionPx: Int? = null): ImageBitmap? {
        val baseKey = baseCacheKey(path)
        memoryImages.get(baseKey)?.let { return it }
        val bucket = normalizeDecodeBucket(maxDimensionPx)
        if (bucket != null) {
            memoryImages.get(sizedCacheKey(baseKey, bucket))?.let { return it }
        }
        return memoryImages.get(svgBitmapCacheKey(baseKey, density))
    }

    /** 同步读取内存缓存中该路径已解码的最清晰版本（供全屏灯箱作即时过渡图，避免回退到 480px 缩略图）。 */
    fun cachedAnyBitmap(path: String, density: Float): ImageBitmap? {
        val baseKey = baseCacheKey(path)
        memoryImages.get(baseKey)?.let { return it }
        memoryImages.get(svgBitmapCacheKey(baseKey, density))?.let { return it }
        for (index in DECODE_BUCKETS.lastIndex downTo 0) {
            memoryImages.get(sizedCacheKey(baseKey, DECODE_BUCKETS[index]))?.let { return it }
        }
        return null
    }

    /** 将本地已编码好的上传字节直接写入当前命名空间磁盘缓存（可选同步预热内存），避免刚上传完又走网络重下。 */
    suspend fun seedCache(path: String, bytes: ByteArray, mimeTypeHint: String? = null, warmMemory: Boolean = false) {
        if (path.isBlank() || bytes.isEmpty()) return
        val namespace = currentNamespaceKey()
        val dir = namespaceDirectory(origin = origin, userId = userId, spaceSlug = spaceSlug)
        val fileName = hashed(path)
        val isSvg = mimeTypeHint?.lowercase()?.contains("svg") == true
        val targetFile = if (isSvg) File(dir, "$fileName.svg") else File(dir, fileName)

        withContext(io) {
            runCatching {
                dir.mkdirs()
                writeBytesAtomically(targetFile, bytes)
            }
        }
        if (isSvg) {
            if (currentNamespaceKey() == namespace) {
                synchronized(memorySvgs) { memorySvgs["$namespace|$path"] = String(bytes) }
            }
            return
        }
        if (warmMemory) {
            val decoded = withContext(defaultDispatcher) {
                decodeBitmapFromFile(targetFile, maxDimensionPx = null)?.bitmap
            }
            if (decoded != null && currentNamespaceKey() == namespace) {
                memoryImages.put("$namespace|$path", decoded)
            }
        }
    }

    /** 确保媒体已落盘并返回原始二进制缓存文件及 MIME（SVG 返回 null，由调用方光栅化导出）。 */
    suspend fun loadCachedFile(path: String, mimeTypeHint: String? = null): CachedMediaFile? =
        when (val stored = ensureStoredMedia(path = path, mimeTypeHint = mimeTypeHint)) {
            is StoredMedia.BinaryFile -> CachedMediaFile(file = stored.file, mimeType = stored.mimeType)
            is StoredMedia.Svg, null -> null
        }

    /**
     * 加载并返回可直接渲染的位图：
     * 普通位图按 [maxDimensionPx] 分档降采样解码（未指定时解全尺寸）；SVG 在后台按屏幕密度光栅化。
     */
    suspend fun loadBitmap(
        path: String,
        density: Float,
        mimeTypeHint: String? = null,
        maxDimensionPx: Int? = null,
    ): ImageBitmap? {
        cachedBitmap(path = path, density = density, maxDimensionPx = maxDimensionPx)?.let { return it }

        val namespace = currentNamespaceKey()
        val baseKey = "$namespace|$path"
        val bucket = normalizeDecodeBucket(maxDimensionPx)

        return when (val stored = ensureStoredMedia(path = path, mimeTypeHint = mimeTypeHint)) {
            is StoredMedia.BinaryFile -> {
                val targetKey = if (bucket != null) sizedCacheKey(baseKey, bucket) else baseKey
                memoryImages.get(baseKey)?.let { return it }
                memoryImages.get(targetKey)?.let { return it }

                val decoded = withContext(defaultDispatcher) {
                    decodeBitmapFromFile(stored.file, maxDimensionPx = bucket)
                }
                if (decoded == null) {
                    // 文件损坏或解码失败：清掉无效磁盘缓存，避免永久占用。
                    withContext(io) { runCatching { stored.file.delete() } }
                    return null
                }
                if (currentNamespaceKey() == namespace) {
                    val cacheKey = if (decoded.isFullResolution) baseKey else targetKey
                    memoryImages.put(cacheKey, decoded.bitmap)
                }
                decoded.bitmap
            }

            is StoredMedia.Svg -> {
                val cacheKey = svgBitmapCacheKey(baseKey = baseKey, density = density)
                memoryImages.get(cacheKey)?.let { return it }
                val bitmap = withContext(defaultDispatcher) {
                    decodeSvgBitmap(markup = stored.markup, density = density)
                }
                if (bitmap != null && currentNamespaceKey() == namespace) {
                    memoryImages.put(cacheKey, bitmap)
                }
                bitmap
            }

            null -> null
        }
    }

    /** 主入口：内存 → 磁盘 → 网络（全尺寸加载）；相同路径的并发加载自动合并为一次请求。 */
    suspend fun load(path: String, mimeTypeHint: String? = null): MediaPayload? {
        val namespace = currentNamespaceKey()
        val baseKey = "$namespace|$path"
        memoryImages.get(baseKey)?.let { return MediaPayload.Image(it) }
        synchronized(memorySvgs) { memorySvgs[baseKey] }?.let { return MediaPayload.Svg(it) }

        return when (val stored = ensureStoredMedia(path = path, mimeTypeHint = mimeTypeHint)) {
            is StoredMedia.Svg -> MediaPayload.Svg(stored.markup)

            is StoredMedia.BinaryFile -> {
                val decoded = withContext(defaultDispatcher) {
                    decodeBitmapFromFile(stored.file, maxDimensionPx = null)
                }
                if (decoded == null) {
                    withContext(io) { runCatching { stored.file.delete() } }
                    null
                } else {
                    if (currentNamespaceKey() == namespace) {
                        memoryImages.put(baseKey, decoded.bitmap)
                    }
                    MediaPayload.Image(decoded.bitmap)
                }
            }

            null -> null
        }
    }

    private suspend fun ensureStoredMedia(path: String, mimeTypeHint: String?): StoredMedia? {
        val namespace = currentNamespaceKey()
        val baseKey = "$namespace|$path"
        synchronized(memorySvgs) { memorySvgs[baseKey] }?.let { return StoredMedia.Svg(it) }

        val deferred = synchronized(inFlightLock) {
            val existing = inFlight[baseKey]
            if (existing != null && !existing.isCancelled) {
                existing
            } else {
                val created = downloadScope.async {
                    fetchToDiskIfNeeded(path = path, mimeTypeHint = mimeTypeHint)
                }
                inFlight[baseKey] = created
                created.invokeOnCompletion {
                    synchronized(inFlightLock) {
                        if (inFlight[baseKey] === created) {
                            inFlight.remove(baseKey)
                        }
                    }
                }
                created
            }
        }

        val result = deferred.await()
        if (result is StoredMedia.Svg && currentNamespaceKey() == namespace) {
            synchronized(memorySvgs) { memorySvgs[baseKey] = result.markup }
        }
        return result
    }

    private fun cancelAllInFlight() {
        val jobs = synchronized(inFlightLock) {
            val snapshot = inFlight.values.toList()
            inFlight.clear()
            snapshot
        }
        for (job in jobs) {
            job.cancel()
        }
    }

    private suspend fun fetchToDiskIfNeeded(path: String, mimeTypeHint: String?): StoredMedia? = withContext(io) {
        val dir = namespaceDirectory(origin = origin, userId = userId, spaceSlug = spaceSlug)
        val fileName = hashed(path)
        val dataFile = File(dir, fileName)
        val svgFile = File(dir, "$fileName.svg")

        // 磁盘命中（SVG 先查，同一内容不会同时以两种形式落盘）。
        if (svgFile.isFile) {
            runCatching { svgFile.readText() }.getOrNull()?.let { return@withContext StoredMedia.Svg(it) }
        }
        if (dataFile.isFile && dataFile.length() > 0L) {
            return@withContext StoredMedia.BinaryFile(
                file = dataFile,
                mimeType = detectBinaryMimeFromFile(dataFile, mimeTypeHint),
            )
        }

        val url = resolveUrl(path) ?: return@withContext null
        // 遇到瞬时网络超时或 5xx 时自动重试 1 次（401 / 4xx 不重试）。
        for (attempt in 0..1) {
            when (
                val outcome = downloadOnce(
                    url = url,
                    dir = dir,
                    dataFile = dataFile,
                    svgFile = svgFile,
                    mimeTypeHint = mimeTypeHint,
                )
            ) {
                is DownloadOutcome.Success -> return@withContext outcome.stored
                DownloadOutcome.TerminalFailure -> return@withContext null
                DownloadOutcome.RetryableFailure -> if (attempt == 1) return@withContext null
            }
        }
        null
    }

    private sealed interface DownloadOutcome {
        data class Success(val stored: StoredMedia) : DownloadOutcome
        data object RetryableFailure : DownloadOutcome
        data object TerminalFailure : DownloadOutcome
    }

    private suspend fun downloadOnce(
        url: String,
        dir: File,
        dataFile: File,
        svgFile: File,
        mimeTypeHint: String?,
    ): DownloadOutcome {
        val token = bearerToken
        return try {
            client.prepareGet(url) {
                if (!token.isNullOrEmpty()) header(HttpHeaders.Authorization, "Bearer $token")
            }.execute { response ->
                when {
                    response.status.value == 401 -> {
                        // 只在"发出去的令牌仍是当前令牌"时通知会话失效。
                        if (!token.isNullOrEmpty() && token == bearerToken) {
                            unauthorizedHandler?.invoke()
                        }
                        DownloadOutcome.TerminalFailure
                    }

                    response.status.value in 400..499 -> DownloadOutcome.TerminalFailure

                    response.status.value !in 200..299 -> DownloadOutcome.RetryableFailure

                    else -> {
                        val bytes = response.bodyAsBytes()
                        if (bytes.isEmpty()) return@execute DownloadOutcome.RetryableFailure
                        val contentType = response.headers[HttpHeaders.ContentType]
                            ?.substringBefore(';')
                            ?.trim()
                            ?.lowercase()
                            .orEmpty()
                        val looksSvg = contentType.contains("svg") ||
                            mimeTypeHint?.lowercase()?.contains("svg") == true ||
                            String(bytes.take(200).toByteArray()).contains("<svg")
                        dir.mkdirs()
                        if (looksSvg) {
                            val markup = String(bytes)
                            runCatching { writeBytesAtomically(svgFile, bytes) }
                            DownloadOutcome.Success(StoredMedia.Svg(markup))
                        } else {
                            val written = runCatching { writeBytesAtomically(dataFile, bytes) }.isSuccess &&
                                dataFile.isFile &&
                                dataFile.length() > 0L
                            if (!written) {
                                return@execute DownloadOutcome.RetryableFailure
                            }
                            val resolvedMime = detectBinaryMimeFromHeader(
                                headerBytes = bytes.take(16).toByteArray(),
                                fallbackMime = contentType.ifEmpty { mimeTypeHint },
                            )
                            DownloadOutcome.Success(StoredMedia.BinaryFile(file = dataFile, mimeType = resolvedMime))
                        }
                    }
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            DownloadOutcome.RetryableFailure
        }
    }

    private sealed interface StoredMedia {
        data class Svg(val markup: String) : StoredMedia
        data class BinaryFile(val file: File, val mimeType: String?) : StoredMedia
    }

    private data class DecodedBitmapResult(val bitmap: ImageBitmap, val isFullResolution: Boolean)

    private fun decodeBitmapFromFile(file: File, maxDimensionPx: Int?): DecodedBitmapResult? {
        if (!file.isFile || file.length() <= 0L) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val sampleSize = if (maxDimensionPx != null) {
            computeDecodeSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
        } else {
            1
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
        return DecodedBitmapResult(
            bitmap = bitmap.asImageBitmap(),
            isFullResolution = sampleSize <= 1,
        )
    }

    private fun detectBinaryMimeFromFile(file: File, fallbackMime: String?): String? {
        val header = runCatching {
            val buf = ByteArray(16)
            val read = file.inputStream().use { it.read(buf) }
            if (read > 0) buf.copyOf(read) else ByteArray(0)
        }.getOrDefault(ByteArray(0))
        return detectBinaryMimeFromHeader(header, fallbackMime)
    }

    private fun detectBinaryMimeFromHeader(headerBytes: ByteArray, fallbackMime: String?): String? {
        if (headerBytes.size >= 8 &&
            headerBytes[0] == 0x89.toByte() &&
            headerBytes[1] == 0x50.toByte() &&
            headerBytes[2] == 0x4E.toByte() &&
            headerBytes[3] == 0x47.toByte()
        ) {
            return PhotoPreprocessor.MIME_PNG
        }
        if (headerBytes.size >= 12 &&
            headerBytes[0] == 0x52.toByte() &&
            headerBytes[1] == 0x49.toByte() &&
            headerBytes[2] == 0x46.toByte() &&
            headerBytes[3] == 0x46.toByte() &&
            headerBytes[8] == 0x57.toByte() &&
            headerBytes[9] == 0x45.toByte() &&
            headerBytes[10] == 0x42.toByte() &&
            headerBytes[11] == 0x50.toByte()
        ) {
            return PhotoPreprocessor.MIME_WEBP
        }
        if (headerBytes.size >= 3 &&
            headerBytes[0] == 0xFF.toByte() &&
            headerBytes[1] == 0xD8.toByte() &&
            headerBytes[2] == 0xFF.toByte()
        ) {
            return PhotoPreprocessor.MIME_JPEG
        }
        if (headerBytes.size >= 6 &&
            headerBytes[0] == 0x47.toByte() &&
            headerBytes[1] == 0x49.toByte() &&
            headerBytes[2] == 0x46.toByte()
        ) {
            return "image/gif"
        }
        return fallbackMime?.substringBefore(';')?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
    }

    private fun writeBytesAtomically(target: File, bytes: ByteArray) {
        val parent = target.parentFile ?: return
        val tmp = File(parent, "${target.name}.${System.nanoTime()}.tmp")
        try {
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(target)) {
                target.writeBytes(bytes)
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    private fun resolveUrl(relativePath: String): String? {
        if (relativePath.startsWith("http://") || relativePath.startsWith("https://")) {
            return relativePath
        }
        val suffix = if (relativePath.startsWith("/")) relativePath else "/$relativePath"
        return "$origin$suffix"
    }

    private fun userDirectory(origin: String, userId: String): File = File(baseDirectory, hashed("$origin::$userId"))

    private fun namespaceDirectory(origin: String, userId: String, spaceSlug: String): File =
        File(userDirectory(origin = origin, userId = userId), hashed(spaceSlug))

    private fun computeMemoryCacheKiB(): Int {
        val eighthHeapKiB = (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt()
        return eighthHeapKiB.coerceIn(MIN_MEMORY_CACHE_KIB, MAX_MEMORY_CACHE_KIB)
    }

    private fun currentNamespaceKey(): String = "$origin|$userId|$spaceSlug"

    private fun baseCacheKey(path: String): String = "${currentNamespaceKey()}|$path"

    private fun sizedCacheKey(baseKey: String, bucket: Int): String = "$baseKey#max=$bucket"

    private fun svgBitmapCacheKey(baseKey: String, density: Float): String {
        val safeDensity = density.takeIf { it.isFinite() && it > 0f } ?: 1f
        return "$baseKey#svg@${(safeDensity * 100f).roundToInt()}"
    }

    private fun hashed(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }
}
