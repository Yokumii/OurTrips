package cn.yokumi.ourtrips.core.media

import android.graphics.BitmapFactory
import androidx.collection.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import cn.yokumi.ourtrips.core.common.IoDispatcher
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 带认证的媒体加载器，移植自 iOS 的 AuthenticatedImageLoader：
 * 三级缓存（内存 LruCache → 磁盘 → 网络），缓存键与磁盘目录都按 `(origin, userId, spaceSlug)` 隔离，
 * 相对路径自动拼 origin，401 时仅在"发出去的令牌仍是当前令牌"时通知会话层。
 */
@Singleton
class AuthenticatedMediaLoader @Inject constructor(
    @param:MediaCacheDirectory private val baseDirectory: File,
    private val client: HttpClient,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    /** 内存缓存：键为 `origin|userId|spaceSlug|path`，容量约为最大堆内存的四分之一。 */
    private val memoryImages = LruCache<String, ImageBitmap>(
        (Runtime.getRuntime().maxMemory() / 1024L).toInt() / 4,
    )

    private val memorySvgs = HashMap<String, String>()
    private val inFlightMutex = Mutex()
    private val inFlight = HashMap<String, Deferred<MediaPayload?>>()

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
            synchronized(memorySvgs) { memorySvgs.clear() }
            memoryImages.evictAll()
        }
    }

    /** 清除内存缓存与磁盘命名空间；[spaceSlug] 为空时清理整个用户的目录。 */
    fun clearNamespace(origin: String, userId: String, spaceSlug: String? = null) {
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
        synchronized(memorySvgs) { memorySvgs.clear() }
        memoryImages.evictAll()
        runCatching { baseDirectory.deleteRecursively() }
    }

    /** 主入口：内存 → 磁盘 → 网络；相同路径的并发加载自动合并为一次请求。 */
    suspend fun load(path: String, mimeTypeHint: String? = null): MediaPayload? = coroutineScope {
        val cacheKey = "$origin|$userId|$spaceSlug|$path"

        memoryImages.get(cacheKey)?.let { return@coroutineScope MediaPayload.Image(it) }
        synchronized(memorySvgs) { memorySvgs[cacheKey] }?.let { return@coroutineScope MediaPayload.Svg(it) }

        val deferred: Deferred<MediaPayload?>
        inFlightMutex.withLock {
            val existing = inFlight[cacheKey]
            if (existing != null) {
                deferred = existing
            } else {
                deferred = async { loadUncached(path = path, mimeTypeHint = mimeTypeHint) }
                inFlight[cacheKey] = deferred
            }
        }
        try {
            val result = deferred.await()
            when (result) {
                is MediaPayload.Image -> memoryImages.put(cacheKey, result.bitmap)
                is MediaPayload.Svg -> synchronized(memorySvgs) { memorySvgs[cacheKey] = result.markup }
                null -> Unit
            }
            result
        } finally {
            inFlightMutex.withLock { inFlight.remove(cacheKey) }
        }
    }

    private suspend fun loadUncached(path: String, mimeTypeHint: String?): MediaPayload? =
        withContext(io) {
            val dir = namespaceDirectory(origin = origin, userId = userId, spaceSlug = spaceSlug)
            val fileName = hashed(path)
            val dataFile = File(dir, fileName)
            val svgFile = File(dir, "$fileName.svg")

            // 磁盘命中（SVG 先查，同一内容不会同时以两种形式落盘）。
            runCatching { svgFile.readText() }.getOrNull()?.let { return@withContext MediaPayload.Svg(it) }
            runCatching { dataFile.readBytes() }
                .getOrNull()
                ?.let { bytes -> decodeBitmap(bytes)?.let { return@withContext MediaPayload.Image(it) } }

            val url = resolveUrl(path) ?: return@withContext null
            val token = bearerToken
            val download = try {
                client.prepareGet(url) {
                    if (!token.isNullOrEmpty()) header(HttpHeaders.Authorization, "Bearer $token")
                }.execute { response ->
                    when {
                        response.status.value == 401 -> {
                            // 只在"发出去的令牌仍是当前令牌"时通知会话失效。
                            if (!token.isNullOrEmpty() && token == bearerToken) {
                                unauthorizedHandler?.invoke()
                            }
                            null
                        }

                        response.status.value !in 200..299 -> null

                        else -> {
                            val bytes = response.bodyAsBytes()
                            val contentType = response.headers[HttpHeaders.ContentType]?.lowercase().orEmpty()
                            val looksSvg = contentType.contains("svg") ||
                                mimeTypeHint?.lowercase()?.contains("svg") == true ||
                                String(bytes.take(200).toByteArray()).contains("<svg")
                            dir.mkdirs()
                            if (looksSvg) {
                                val markup = String(bytes)
                                runCatching { svgFile.writeText(markup) }
                                Download.SvgText(markup)
                            } else {
                                runCatching { dataFile.writeBytes(bytes) }
                                Download.BitmapBytes(bytes)
                            }
                        }
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                null
            }

            val payload = when (download) {
                is Download.SvgText -> MediaPayload.Svg(download.markup)
                is Download.BitmapBytes -> decodeBitmap(download.bytes)?.let { MediaPayload.Image(it) }
                null -> null
            }
            if (payload == null && download != null) {
                // 下载成功但解码失败：清掉刚写的缓存文件，避免永久占用。
                runCatching { dataFile.delete() }
            }
            payload
        }

    // 下载结果的中转：SVG 是 markup，其余是原始字节。
    private sealed interface Download {
        data class SvgText(val markup: String) : Download
        class BitmapBytes(val bytes: ByteArray) : Download
    }

    private fun decodeBitmap(bytes: ByteArray): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }

    private fun resolveUrl(relativePath: String): String? {
        if (relativePath.startsWith("http://") || relativePath.startsWith("https://")) {
            return relativePath
        }
        val suffix = if (relativePath.startsWith("/")) relativePath else "/$relativePath"
        return "$origin$suffix"
    }

    private fun userDirectory(origin: String, userId: String): File =
        File(baseDirectory, hashed("$origin::$userId"))

    private fun namespaceDirectory(origin: String, userId: String, spaceSlug: String): File =
        File(userDirectory(origin = origin, userId = userId), hashed(spaceSlug))

    private fun hashed(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }
}
