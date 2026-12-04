@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package cn.yokumi.ourtrips.core.media

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/**
 * 认证媒体加载器的设备端测试（需要 BitmapFactory 与真实文件系统）：
 * 缓存键、磁盘命中、命名空间隔离、401 通知与清理行为。
 */
@RunWith(AndroidJUnit4::class)
class AuthenticatedMediaLoaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var baseDirectory: File
    private val requestCount = AtomicInteger(0)
    private var unauthorizedCalls = 0
    private val pngBytes: ByteArray by lazy {
        val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xFF336699.toInt())
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        out.toByteArray()
    }

    @Before
    fun setUp() {
        baseDirectory = tempFolder.newFolder("media")
        requestCount.set(0)
        unauthorizedCalls = 0
    }

    private fun newLoader(): AuthenticatedMediaLoader {
        val dispatcher = UnconfinedTestDispatcher()
        val client = HttpClient(
            MockEngine { _ ->
                requestCount.incrementAndGet()
                respond(
                    pngBytes,
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType, listOf("image/png")),
                )
            },
        )
        return AuthenticatedMediaLoader(
            baseDirectory = baseDirectory,
            client = client,
            io = dispatcher,
        ).also { loader ->
            loader.setUnauthorizedHandler { unauthorizedCalls += 1 }
            loader.setNamespace(
                origin = "https://media.example",
                userId = "usr_1",
                spaceSlug = "space-a",
            )
            loader.setToken("token-1")
        }
    }

    @Test
    fun loadsFromNetworkThenServesFromDiskCache() = runBlocking {
        val loader = newLoader()

        val first = loader.load("/api/spaces/space-a/media/m1")
        assertTrue(first is MediaPayload.Image)
        assertEquals(1, requestCount.get())

        // 第二次命中磁盘缓存：不再发请求。
        val second = loader.load("/api/spaces/space-a/media/m1")
        assertTrue(second is MediaPayload.Image)
        assertEquals(1, requestCount.get())
    }

    @Test
    fun namespacesAreIsolatedBySpaceSlug() = runBlocking {
        val loader = newLoader()

        loader.load("/api/spaces/space-a/media/m1")
        loader.setNamespace(origin = "https://media.example", userId = "usr_1", spaceSlug = "space-b")
        loader.load("/api/spaces/space-a/media/m1")

        assertEquals(2, requestCount.get())
    }

    @Test
    fun memoryCacheSurvivesRepeatCallsWithinTheSameNamespace() = runBlocking {
        val loader = newLoader()

        loader.load("/api/spaces/space-a/media/m1")
        loader.load("/api/spaces/space-a/media/m1")

        assertEquals(1, requestCount.get())
    }

    @Test
    fun clearNamespaceRemovesTheDiskDirectory() = runBlocking {
        val loader = newLoader()
        loader.load("/api/spaces/space-a/media/m1")
        val userDir = File(baseDirectory, loaderHash("https://media.example::usr_1"))
        assertTrue(userDir.exists())

        loader.clearNamespace(origin = "https://media.example", userId = "usr_1")

        assertTrue(!userDir.exists())
        // 缓存被清后重新走网络。
        loader.load("/api/spaces/space-a/media/m1")
        assertEquals(2, requestCount.get())
    }

    @Test
    fun unauthorizedResponsesNotifyTheHandlerOnlyWhenTokenIsCurrent() = runBlocking {
        val dispatcher = UnconfinedTestDispatcher()
        val client = HttpClient(
            MockEngine { _ ->
                requestCount.incrementAndGet()
                respond(ByteArray(0), HttpStatusCode.Unauthorized)
            },
        )
        val loader = AuthenticatedMediaLoader(
            baseDirectory = baseDirectory,
            client = client,
            io = dispatcher,
        )
        var notified = 0
        loader.setUnauthorizedHandler { notified += 1 }
        loader.setNamespace(origin = "https://media.example", userId = "usr_1", spaceSlug = "space-a")
        loader.setToken("token-1")

        assertNull(loader.load("/api/spaces/space-a/media/m1"))
        assertEquals(1, notified)

        // 换上新的当前令牌后再次收到 401：仍按约定通知（是否登出由会话层防抖决定）。
        loader.setToken("token-2")
        assertNull(loader.load("/api/spaces/space-a/media/m1"))
        assertEquals(2, notified)
    }

    @Test
    fun svgPayloadsAreDetectedFromContentTypeAndCachedAsMarkup() = runBlocking {
        val dispatcher = UnconfinedTestDispatcher()
        val svgMarkup = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"8\" height=\"8\"></svg>"
        val client = HttpClient(
            MockEngine { _ ->
                requestCount.incrementAndGet()
                respond(
                    svgMarkup.toByteArray(),
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType, listOf("image/svg+xml")),
                )
            },
        )
        val loader = AuthenticatedMediaLoader(
            baseDirectory = baseDirectory,
            client = client,
            io = dispatcher,
        )
        loader.setNamespace(origin = "https://media.example", userId = "usr_1", spaceSlug = "space-a")

        val first = loader.load("/api/spaces/space-a/media/demo.svg")
        assertTrue(first is MediaPayload.Svg)
        val second = loader.load("/api/spaces/space-a/media/demo.svg")
        assertTrue(second is MediaPayload.Svg)
        assertEquals(1, requestCount.get())
    }

    // 与 AuthenticatedMediaLoader 相同的目录哈希：按前 16 字节十六进制截断。
    private fun loaderHash(text: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }
}
