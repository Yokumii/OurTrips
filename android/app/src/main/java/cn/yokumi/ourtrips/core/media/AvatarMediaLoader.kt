package cn.yokumi.ourtrips.core.media

import android.graphics.BitmapFactory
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
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 从邮箱地址解析 QQ 头像地址（当前仅支持数字 QQ 邮箱），与 iOS 的 AvatarResolver 一致；
 * 非 QQ 邮箱返回 null，界面继续使用首字母徽章。
 */
object AvatarResolver {
    private val qqEmailRegex = Regex("""^([1-9]\d{4,10})@qq\.com$""", RegexOption.IGNORE_CASE)

    fun qqNumber(email: String?): String? =
        email?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { qqEmailRegex.matchEntire(it)?.groupValues?.get(1) }

    fun qqAvatarUrl(email: String?, size: Int = 640): String? =
        qqNumber(email)?.let { "https://q1.qlogo.cn/g?b=qq&nk=$it&s=$size" }
}

/**
 * QQ 头像加载器，移植自 iOS 的 AvatarImageLoader：
 * 内存之外提供磁盘缓存（7 天 TTL、过期后作为网络失败的兜底）、30 分钟失败负缓存与并发去重。
 */
@Singleton
class AvatarMediaLoader @Inject constructor(
    @param:AvatarCacheDirectory private val baseDirectory: File,
    private val client: HttpClient,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    companion object {
        /** 磁盘缓存有效期：7 天。 */
        const val CACHE_TTL_MS: Long = 7 * 24 * 60 * 60 * 1000L

        /** 失败负缓存：30 分钟内不重复请求。 */
        const val FAILURE_TTL_MS: Long = 30 * 60 * 1000L
    }

    private val inFlightMutex = Mutex()
    private val inFlight = HashMap<String, Deferred<ImageBitmap?>>()
    private val failedAt = ConcurrentHashMap<String, Long>()

    suspend fun load(email: String?): ImageBitmap? = coroutineScope {
        val qq = AvatarResolver.qqNumber(email) ?: return@coroutineScope null
        val file = diskFile(qq)

        // 磁盘缓存（新鲜则直接返回，过期则留作兜底）。
        var staleBitmap: ImageBitmap? = null
        if (file.exists()) {
            val fresh = System.currentTimeMillis() - file.lastModified() < CACHE_TTL_MS
            val bitmap = runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
            if (bitmap != null) {
                if (fresh) return@coroutineScope bitmap
                staleBitmap = bitmap
            }
        }

        // 失败负缓存期内：用过期磁盘兜底。
        val lastFailure = failedAt[qq]
        if (lastFailure != null && System.currentTimeMillis() - lastFailure < FAILURE_TTL_MS) {
            return@coroutineScope staleBitmap
        }

        val deferred: Deferred<ImageBitmap?>
        inFlightMutex.withLock {
            val existing = inFlight[qq]
            if (existing != null) {
                deferred = existing
            } else {
                deferred = async { fetch(qq = qq, fallback = staleBitmap) }
                inFlight[qq] = deferred
            }
        }
        try {
            deferred.await()
        } finally {
            inFlightMutex.withLock { inFlight.remove(qq) }
        }
    }

    private suspend fun fetch(qq: String, fallback: ImageBitmap?): ImageBitmap? = withContext(io) {
        val url = AvatarResolver.qqAvatarUrl(email = "$qq@qq.com") ?: return@withContext fallback
        val bytes = try {
            client.prepareGet(url) {
                header(HttpHeaders.Accept, "image/*")
            }.execute { response ->
                if (response.status.value !in 200..299) null else response.bodyAsBytes()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            null
        }

        val bitmap = bytes?.let {
            runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull()
        }
        if (bitmap != null) {
            failedAt.remove(qq)
            runCatching {
                val file = diskFile(qq)
                file.parentFile?.mkdirs()
                file.writeBytes(bytes)
            }
            bitmap
        } else {
            failedAt[qq] = System.currentTimeMillis()
            fallback
        }
    }

    private fun diskFile(qq: String): File =
        File(baseDirectory, "qq-$qq.img")
}
