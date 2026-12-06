@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package cn.yokumi.ourtrips.core.media

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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

    @Test
    fun decodeSvgBitmapFillsEntireHighDensityCanvasForFixedSizeSvg() {
        val svgMarkup =
            """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 800 600" width="800" height="600">""" +
                """<rect width="800" height="600" fill="#FF3300"/></svg>"""

        val imageBitmap = decodeSvgBitmap(markup = svgMarkup, density = 3f)
        assertNotNull(imageBitmap)
        val bitmap = imageBitmap!!.asAndroidBitmap()

        assertEquals(1280, bitmap.width)
        assertEquals(960, bitmap.height)
        assertCanvasFilled(bitmap = bitmap, expectedColor = 0xFFFF3300.toInt())
    }

    @Test
    fun decodeSvgBitmapFillsCanvasForViewBoxOnlyAndFixedSizeWithoutViewBox() {
        val viewBoxOnly =
            """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 400 200">""" +
                """<rect width="400" height="200" fill="#22AA44"/></svg>"""
        val viewBoxBitmap = decodeSvgBitmap(markup = viewBoxOnly, density = 2f)!!.asAndroidBitmap()
        assertEquals(800, viewBoxBitmap.width)
        assertEquals(400, viewBoxBitmap.height)
        assertCanvasFilled(bitmap = viewBoxBitmap, expectedColor = 0xFF22AA44.toInt())

        val fixedSizeOnly =
            """<svg xmlns="http://www.w3.org/2000/svg" width="200" height="100">""" +
                """<rect width="200" height="100" fill="#3366FF"/></svg>"""
        val fixedBitmap = decodeSvgBitmap(markup = fixedSizeOnly, density = 3f)!!.asAndroidBitmap()
        assertEquals(600, fixedBitmap.width)
        assertEquals(300, fixedBitmap.height)
        assertCanvasFilled(bitmap = fixedBitmap, expectedColor = 0xFF3366FF.toInt())
    }

    @Test
    fun loadBitmapCachesRasterizedSvgAndEvictsOnNamespaceChange() = runBlocking {
        val dispatcher = UnconfinedTestDispatcher()
        val svgMarkup =
            """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 80 60" width="80" height="60">""" +
                """<rect width="80" height="60" fill="#FF3300"/></svg>"""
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
            defaultDispatcher = dispatcher,
        )
        loader.setNamespace(origin = "https://media.example", userId = "usr_1", spaceSlug = "space-a")

        val path = "/api/spaces/space-a/media/card.svg"
        assertNull(loader.cachedBitmap(path = path, density = 2f))

        val loaded = loader.loadBitmap(path = path, density = 2f)
        assertNotNull(loaded)
        assertNotNull(loader.cachedBitmap(path = path, density = 2f))
        assertEquals(1, requestCount.get())

        val cached = loader.loadBitmap(path = path, density = 2f)
        assertNotNull(cached)
        assertEquals(1, requestCount.get())

        loader.setNamespace(origin = "https://media.example", userId = "usr_1", spaceSlug = "space-b")
        assertNull(loader.cachedBitmap(path = path, density = 2f))
    }

    @Test
    fun seedCacheAvoidsNetworkAndLoadCachedFileReturnsOriginalBytes() = runBlocking {
        val loader = newLoader()
        val path = "/api/spaces/space-a/media/seeded"

        loader.seedCache(path = path, bytes = pngBytes, mimeTypeHint = "image/png", warmMemory = true)

        assertNotNull(loader.cachedBitmap(path = path, density = 2f))
        val loaded = loader.loadBitmap(path = path, density = 2f)
        assertNotNull(loaded)
        val cachedFile = loader.loadCachedFile(path = path)
        assertNotNull(cachedFile)
        assertEquals("image/png", cachedFile!!.mimeType)
        assertTrue(cachedFile.file.readBytes().contentEquals(pngBytes))
        assertEquals(0, requestCount.get())
    }

    @Test
    fun loadBitmapDownsamplesForLargeImageAndReusesSingleDiskDownload() = runBlocking {
        val largeBitmap = Bitmap.createBitmap(2560, 1920, Bitmap.Config.ARGB_8888)
        largeBitmap.eraseColor(0xFF4488CC.toInt())
        val largeOut = ByteArrayOutputStream()
        largeBitmap.compress(Bitmap.CompressFormat.JPEG, 90, largeOut)
        largeBitmap.recycle()
        val largeBytes = largeOut.toByteArray()

        val dispatcher = UnconfinedTestDispatcher()
        val client = HttpClient(
            MockEngine { _ ->
                requestCount.incrementAndGet()
                respond(
                    largeBytes,
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType, listOf("image/jpeg")),
                )
            },
        )
        val loader = AuthenticatedMediaLoader(
            baseDirectory = baseDirectory,
            client = client,
            io = dispatcher,
            defaultDispatcher = dispatcher,
        )
        loader.setNamespace(origin = "https://media.example", userId = "usr_1", spaceSlug = "space-a")
        loader.setToken("token-1")

        val path = "/api/spaces/space-a/media/large"
        val preview = loader.loadBitmap(path = path, density = 3f, maxDimensionPx = 1080)
        assertNotNull(preview)
        assertEquals(1280, preview!!.width)
        assertEquals(960, preview.height)
        assertNotNull(loader.cachedAnyBitmap(path = path, density = 3f))
        assertEquals(1, requestCount.get())

        // 打开灯箱解码全尺寸时直接复用磁盘文件，不重复发网络请求。
        val full = loader.loadBitmap(path = path, density = 3f, maxDimensionPx = null)
        assertNotNull(full)
        assertEquals(2560, full!!.width)
        assertEquals(1920, full.height)
        assertEquals(1, requestCount.get())
    }

    @Test
    fun cancellingOneCallerDoesNotCancelOrPoisonInFlightDownloadForOthers() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val dispatcher = UnconfinedTestDispatcher()
        val client = HttpClient(
            MockEngine { _ ->
                requestCount.incrementAndGet()
                started.complete(Unit)
                gate.await()
                respond(
                    pngBytes,
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType, listOf("image/png")),
                )
            },
        )
        val loader = AuthenticatedMediaLoader(
            baseDirectory = baseDirectory,
            client = client,
            io = dispatcher,
            defaultDispatcher = dispatcher,
        )
        loader.setNamespace(origin = "https://media.example", userId = "usr_1", spaceSlug = "space-a")

        val path = "/api/spaces/space-a/media/shared"
        val firstCaller = launch { loader.loadBitmap(path = path, density = 2f) }
        started.await()

        // 模拟第一个 Composable 离场取消，不应中断正在进行的下载或污染后续调用方。
        firstCaller.cancel()
        gate.complete(Unit)

        val secondResult = loader.loadBitmap(path = path, density = 2f)
        assertNotNull(secondResult)
        assertEquals(1, requestCount.get())
    }

    private fun assertCanvasFilled(bitmap: Bitmap, expectedColor: Int) {
        val points = listOf(
            2 to 2,
            (bitmap.width - 3) to 2,
            2 to (bitmap.height - 3),
            (bitmap.width - 3) to (bitmap.height - 3),
            (bitmap.width / 2) to (bitmap.height / 2),
        )
        for ((x, y) in points) {
            assertEquals("Pixel mismatch at ($x, $y)", expectedColor, bitmap.getPixel(x, y))
        }
    }

    // 与 AuthenticatedMediaLoader 相同的目录哈希：按前 16 字节十六进制截断。
    private fun loaderHash(text: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }
}
