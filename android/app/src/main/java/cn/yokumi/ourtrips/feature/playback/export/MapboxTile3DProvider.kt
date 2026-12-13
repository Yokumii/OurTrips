package cn.yokumi.ourtrips.feature.playback.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import cn.yokumi.ourtrips.core.geo.LatLng
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.isSuccess
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.tan
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** 静态地图栅格瓦片坐标键（Web Mercator Slippy Map 规则）。 */
internal data class MapTileKey(val z: Int, val x: Int, val y: Int)

/** 静态栅格瓦片坐标换算与预算规划纯数学工具（支持本地 JVM 单测）。 */
internal object MapboxTileMath {
    const val MAX_OVERVIEW_TILES: Int = 16
    const val MAX_TOTAL_TILES: Int = 28
    private const val MIN_TILE_ZOOM: Int = 2
    private const val MAX_TILE_ZOOM: Int = 11
    private const val MAX_MERCATOR_LAT: Double = 85.051129

    fun tileXY(lat: Double, lng: Double, z: Int): Pair<Int, Int> {
        val n = (1 shl z).toDouble()
        val x = floor((lng + 180.0) / 360.0 * n).toInt()
        val clampedLat = lat.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT)
        val latRad = clampedLat * PI / 180.0
        val y = floor((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n).toInt()
        val maxIdx = (1 shl z) - 1
        return x.coerceIn(0, maxIdx) to y.coerceIn(0, maxIdx)
    }

    /** 依据旅程包围盒与前 6 个站点规划瓦片下载集合（上限 [MAX_TOTAL_TILES] 张）。 */
    fun planTileKeys(routePoints: List<LatLng>, stopCoords: List<LatLng>, canvasSize: CanvasSize): List<MapTileKey> {
        val allPoints = routePoints.ifEmpty { stopCoords }
        if (allPoints.isEmpty()) return emptyList()

        val overviewCam = VideoCamera.overview(points = allPoints, mapRect = canvasSize.fullRect())
        val overviewZ = overviewCam.zoom.roundToInt().coerceIn(MIN_TILE_ZOOM, MAX_TILE_ZOOM)

        val keys = LinkedHashSet<MapTileKey>(MAX_TOTAL_TILES)
        val minLat = allPoints.minOf { it.latitude }
        val maxLat = allPoints.maxOf { it.latitude }
        val minLng = allPoints.minOf { it.longitude }
        val maxLng = allPoints.maxOf { it.longitude }

        val (nwX, nwY) = tileXY(maxLat, minLng, overviewZ)
        val (seX, seY) = tileXY(minLat, maxLng, overviewZ)
        val maxOverviewIdx = (1 shl overviewZ) - 1
        outer@ for (x in max(0, nwX - 1)..min(maxOverviewIdx, seX + 1)) {
            for (y in max(0, nwY - 1)..min(maxOverviewIdx, seY + 1)) {
                keys.add(MapTileKey(z = overviewZ, x = x, y = y))
                if (keys.size >= MAX_OVERVIEW_TILES) break@outer
            }
        }

        val detailZ = min(MAX_TILE_ZOOM, overviewZ + 2)
        if (detailZ > overviewZ && keys.size < MAX_TOTAL_TILES) {
            val maxDetailIdx = (1 shl detailZ) - 1
            stopsLoop@ for (coord in stopCoords.take(6)) {
                val (cx, cy) = tileXY(coord.latitude, coord.longitude, detailZ)
                for (dx in -1..1) {
                    for (dy in -1..1) {
                        val nx = cx + dx
                        val ny = cy + dy
                        if (nx in 0..maxDetailIdx && ny in 0..maxDetailIdx) {
                            keys.add(MapTileKey(z = detailZ, x = nx, y = ny))
                        }
                        if (keys.size >= MAX_TOTAL_TILES) break@stopsLoop
                    }
                }
            }
        }

        return keys.toList()
    }
}

/**
 * Tier 2 离屏底图提供者：并发预取 Mapbox `512px@2x` 静态栅格瓦片，
 * 平视模式直接绘制，3D Flyover 模式下借助 [Matrix.setPolyToPoly] 执行透视梯形变换。
 */
internal class MapboxTile3DProvider(
    private val httpClient: HttpClient,
    private val plan: TripVideoPlan,
    private val token: String,
    private val isDark: Boolean,
    private val canvasSize: CanvasSize,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BasemapFrameProvider {

    override val tier: BasemapTier = BasemapTier.MAPBOX_RASTER_TILES

    @Volatile
    private var isCancelled = false

    private val tiles = HashMap<MapTileKey, Bitmap>()
    private var sortedZooms: List<Int> = emptyList()
    private var reusablePlaneBitmap: Bitmap? = null

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bgColor: Int = if (isDark) AndroidColor.rgb(17, 17, 16) else AndroidColor.rgb(253, 253, 252)
    private val washColor: Int = if (isDark) {
        AndroidColor.argb(41, 0, 0, 0)
    } else {
        AndroidColor.argb(36, 253, 253, 252)
    }

    override suspend fun prepare(initialCamera: VideoCamera): Boolean {
        if (isCancelled || token.isBlank()) return false
        val stopCoords = plan.stops.mapNotNull { it.coordinate }
        val keys = MapboxTileMath.planTileKeys(
            routePoints = plan.plannedRoute,
            stopCoords = stopCoords,
            canvasSize = canvasSize,
        )
        if (keys.isEmpty()) return false

        val styleId = if (isDark) "dark-v11" else "light-v11"
        val loaded = withContext(ioDispatcher) {
            coroutineScope {
                keys.map { key ->
                    async {
                        if (isCancelled) return@async null
                        val url =
                            "https://api.mapbox.com/styles/v1/mapbox/$styleId/tiles/512/" +
                                "${key.z}/${key.x}/${key.y}@2x?access_token=$token"
                        withTimeoutOrNull(TILE_REQUEST_TIMEOUT_MS.milliseconds) {
                            runCatching {
                                val response = httpClient.get(url)
                                if (!response.status.isSuccess()) return@runCatching null
                                val bytes = response.bodyAsBytes()
                                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching null
                                key to bmp
                            }.getOrNull()
                        }
                    }
                }.awaitAll().filterNotNull()
            }
        }

        if (isCancelled) {
            loaded.forEach { (_, bmp) -> if (!bmp.isRecycled) bmp.recycle() }
            return false
        }

        for ((key, bmp) in loaded) {
            tiles[key] = bmp
        }
        sortedZooms = tiles.keys.map { it.z }.distinct().sorted()
        return tiles.isNotEmpty()
    }

    override fun drawBackdrop(canvas: Canvas, camera: VideoCamera) {
        canvas.drawColor(bgColor)
        if (tiles.isEmpty()) return

        val desiredZ = camera.zoom.roundToInt()
        val chosenZ = sortedZooms.minByOrNull { abs(it - desiredZ) } ?: desiredZ
        val orderedZooms = sortedZooms.filter { it <= chosenZ }.ifEmpty { listOf(chosenZ) }
        val worldPixels = 512.0 * 2.0.pow(camera.zoom)

        if (camera.pitch < 0.5 && abs(camera.bearing) < 0.5) {
            drawFlatTiles(canvas = canvas, camera = camera, zooms = orderedZooms, worldPixels = worldPixels)
        } else {
            drawPerspectiveTiles(canvas = canvas, camera = camera, zooms = orderedZooms, worldPixels = worldPixels)
        }

        // 暖纸/炭墨轻柔调和层，保持与 Story 卡片视觉统一
        canvas.drawColor(washColor)
    }

    private fun drawFlatTiles(canvas: Canvas, camera: VideoCamera, zooms: List<Int>, worldPixels: Double) {
        val dst = RectF()
        for (z in zooms) {
            val nz = (1 shl z).toDouble()
            val maxIdx = (1 shl z) - 1
            val tSize = worldPixels / nz

            val minTX = max(0, floor((camera.centerX + (0.0 - camera.anchorX) / worldPixels) * nz).toInt() - 1)
            val maxTX = min(
                maxIdx,
                ceil((camera.centerX + (canvasSize.width - camera.anchorX) / worldPixels) * nz).toInt() + 1,
            )
            val minTY = max(0, floor((camera.centerY + (0.0 - camera.anchorY) / worldPixels) * nz).toInt() - 1)
            val maxTY = min(
                maxIdx,
                ceil((camera.centerY + (canvasSize.height - camera.anchorY) / worldPixels) * nz).toInt() + 1,
            )
            if (minTX > maxTX || minTY > maxTY) continue

            for (tx in minTX..maxTX) {
                for (ty in minTY..maxTY) {
                    val bmp = tiles[MapTileKey(z = z, x = tx, y = ty)] ?: continue
                    val sx = camera.anchorX + (tx / nz - camera.centerX) * worldPixels
                    val sy = camera.anchorY + (ty / nz - camera.centerY) * worldPixels
                    dst.set(
                        (sx - 0.5).toFloat(),
                        (sy - 0.5).toFloat(),
                        (sx + tSize + 0.5).toFloat(),
                        (sy + tSize + 0.5).toFloat(),
                    )
                    canvas.drawBitmap(bmp, null, dst, bitmapPaint)
                }
            }
        }
    }

    private fun drawPerspectiveTiles(canvas: Canvas, camera: VideoCamera, zooms: List<Int>, worldPixels: Double) {
        val halfSpan = max(canvasSize.width, canvasSize.height) * 0.85
        val planeDim = (halfSpan * 2.0).roundToInt().coerceIn(512, MAX_PLANE_DIM)
        val planeScale = planeDim / (halfSpan * 2.0)

        val plane = reusablePlaneBitmap?.takeIf { !it.isRecycled && it.width == planeDim && it.height == planeDim }
            ?: createBitmap(planeDim, planeDim).also {
                reusablePlaneBitmap?.let { old -> if (!old.isRecycled) old.recycle() }
                reusablePlaneBitmap = it
            }

        val planeCanvas = Canvas(plane)
        planeCanvas.drawColor(bgColor)
        planeCanvas.withSave {
            val center = planeDim / 2f
            translate(center, center)
            scale(planeScale.toFloat(), planeScale.toFloat())
            rotate((-camera.bearing).toFloat())

            val radiusWorld = (halfSpan * 1.45) / worldPixels
            val dst = RectF()
            for (z in zooms) {
                val nz = (1 shl z).toDouble()
                val maxIdx = (1 shl z) - 1
                val tSize = worldPixels / nz
                val minTX = max(0, floor((camera.centerX - radiusWorld) * nz).toInt() - 1)
                val maxTX = min(maxIdx, ceil((camera.centerX + radiusWorld) * nz).toInt() + 1)
                val minTY = max(0, floor((camera.centerY - radiusWorld) * nz).toInt() - 1)
                val maxTY = min(maxIdx, ceil((camera.centerY + radiusWorld) * nz).toInt() + 1)
                if (minTX > maxTX || minTY > maxTY) continue

                for (tx in minTX..maxTX) {
                    for (ty in minTY..maxTY) {
                        val bmp = tiles[MapTileKey(z = z, x = tx, y = ty)] ?: continue
                        val ox = (tx / nz - camera.centerX) * worldPixels
                        val oy = (ty / nz - camera.centerY) * worldPixels
                        dst.set(
                            (ox - 0.5).toFloat(),
                            (oy - 0.5).toFloat(),
                            (ox + tSize + 0.5).toFloat(),
                            (oy + tSize + 0.5).toFloat(),
                        )
                        drawBitmap(bmp, null, dst, bitmapPaint)
                    }
                }
            }
        }

        val tl = camera.projectRotatedOffset(-halfSpan, -halfSpan, canvasSize).point
        val tr = camera.projectRotatedOffset(halfSpan, -halfSpan, canvasSize).point
        val br = camera.projectRotatedOffset(halfSpan, halfSpan, canvasSize).point
        val bl = camera.projectRotatedOffset(-halfSpan, halfSpan, canvasSize).point

        val srcQuad = floatArrayOf(
            0f,
            0f,
            planeDim.toFloat(),
            0f,
            planeDim.toFloat(),
            planeDim.toFloat(),
            0f,
            planeDim.toFloat(),
        )
        val dstQuad = floatArrayOf(
            tl.x.toFloat(),
            tl.y.toFloat(),
            tr.x.toFloat(),
            tr.y.toFloat(),
            br.x.toFloat(),
            br.y.toFloat(),
            bl.x.toFloat(),
            bl.y.toFloat(),
        )

        val matrix = Matrix()
        if (matrix.setPolyToPoly(srcQuad, 0, dstQuad, 0, 4)) {
            canvas.drawBitmap(plane, matrix, bitmapPaint)
        }
    }

    override fun cancel() {
        isCancelled = true
    }

    override fun release() {
        isCancelled = true
        tiles.values.forEach { bmp -> if (!bmp.isRecycled) bmp.recycle() }
        tiles.clear()
        reusablePlaneBitmap?.let { bmp -> if (!bmp.isRecycled) bmp.recycle() }
        reusablePlaneBitmap = null
    }

    private companion object {
        const val TILE_REQUEST_TIMEOUT_MS: Long = 4_500L
        const val MAX_PLANE_DIM: Int = 2048
    }
}
