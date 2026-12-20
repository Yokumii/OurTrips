package cn.yokumi.ourtrips.feature.playback.export

import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import cn.yokumi.ourtrips.core.data.preferences.MapProjectionOption
import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.data.preferences.MapStyleOption
import cn.yokumi.ourtrips.core.geo.FogOfWar
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.feature.map.MapboxLocalization
import com.mapbox.bindgen.Value
import com.mapbox.common.MapboxOptions
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.EdgeInsets
import com.mapbox.maps.MapSnapshotOptions
import com.mapbox.maps.Size
import com.mapbox.maps.SnapshotOverlay
import com.mapbox.maps.SnapshotOverlayOptions
import com.mapbox.maps.SnapshotStyleListener
import com.mapbox.maps.Snapshotter
import com.mapbox.maps.Style
import com.mapbox.maps.extension.style.expressions.dsl.generated.literal
import com.mapbox.maps.extension.style.expressions.generated.Expression
import com.mapbox.maps.extension.style.layers.addLayer
import com.mapbox.maps.extension.style.layers.generated.fillLayer
import com.mapbox.maps.extension.style.layers.properties.generated.ProjectionName
import com.mapbox.maps.extension.style.projection.generated.projection
import com.mapbox.maps.extension.style.projection.generated.setProjection
import com.mapbox.maps.extension.style.sources.addSource
import com.mapbox.maps.extension.style.sources.generated.geoJsonSource
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Tier 1 离屏 3D 地图底图提供者（基于 Mapbox Android SDK v11 [Snapshotter]）：
 * - 完整复刻 [cn.yokumi.ourtrips.feature.map.MapboxTravelMap] 的 Standard 3D / Classic 样式、光照预设、迷雾图层与中文本地化；
 * - 利用 [SnapshotOverlay.screenCoordinate] 精确反投影路线与站点，消除 3D 飞越模式下的透视偏差；
 * - 所有 Mapbox Snapshotter 交互均在主线程串行执行，支持超时与协程取消。
 */
internal class MapboxSnapshotterProvider(
    private val context: Context,
    private val canvasSize: CanvasSize,
    private val token: String,
    private val mapSettings: MapSettings,
    private val appearance: TripVideoAppearance,
    private val systemDark: Boolean,
    private val isMapDark: Boolean,
    private val fogWeights: Map<String, Int>,
    private val showFog: Boolean,
) : BasemapFrameProvider {

    override val tier: BasemapTier = BasemapTier.MAPBOX_3D_SNAPSHOT

    @Volatile
    private var isCancelled = false

    @Volatile
    private var isReleased = false

    @Volatile
    private var snapshotter: Snapshotter? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    override suspend fun prepare(initialCamera: VideoCamera): Boolean = withContext(Dispatchers.Main.immediate) {
        if (isCancelled || isReleased || token.isBlank()) return@withContext false

        MapboxLocalization.configureIfNeeded()
        if (MapboxOptions.accessToken != token) {
            MapboxOptions.accessToken = token
        }

        val pointW = max(1f, (canvasSize.width / PIXEL_RATIO).roundToInt().toFloat())
        val pointH = max(1f, (canvasSize.height / PIXEL_RATIO).roundToInt().toFloat())
        val options = MapSnapshotOptions.Builder()
            .size(Size(pointW, pointH))
            .pixelRatio(PIXEL_RATIO)
            .build()

        // 关闭 Snapshotter 默认角落水印，统一由 TripVideoFrameCompositor 在安全区外侧绘制归属文案。
        val overlayOptions = SnapshotOverlayOptions(
            showLogo = false,
            showAttributes = false,
        )
        val instance = runCatching { Snapshotter(context, options, overlayOptions) }.getOrNull()
            ?: return@withContext false
        snapshotter = instance

        val styleLoaded = loadStyleWithTimeout(instance, STYLE_LOAD_TIMEOUT_MS)
        if (!styleLoaded || isCancelled || isReleased) {
            releaseInternal()
            return@withContext false
        }

        val warmup = renderFrameInternal(
            instance = instance,
            request = BasemapFrameRequest(
                camera = initialCamera,
                plannedRoute = emptyList(),
                drawnRoute = emptyList(),
                stops = emptyList(),
                activeTip = null,
                activePlaceLabel = null,
                timeoutMs = WARMUP_TIMEOUT_MS,
            ),
        )
        if (warmup == null || isCancelled || isReleased) {
            warmup?.recycle()
            releaseInternal()
            return@withContext false
        }
        warmup.recycle()
        true
    }

    override suspend fun renderFrame(request: BasemapFrameRequest): ExternalMapFrame? =
        withContext(Dispatchers.Main.immediate) {
            val instance = snapshotter ?: return@withContext null
            if (isCancelled || isReleased) return@withContext null
            renderFrameInternal(instance, request)
        }

    override fun cancel() {
        isCancelled = true
        val instance = snapshotter ?: return
        runOnMainThread {
            runCatching { instance.cancel() }
        }
    }

    override fun release() {
        isReleased = true
        isCancelled = true
        releaseInternal()
    }

    private fun releaseInternal() {
        val instance = snapshotter ?: return
        snapshotter = null
        runOnMainThread {
            runCatching { instance.cancel() }
            runCatching { instance.destroy() }
        }
    }

    private inline fun runOnMainThread(crossinline action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            mainHandler.post { action() }
        }
    }

    private fun resolvedStyleUri(): String {
        val darkOverride: Boolean? = when (appearance) {
            TripVideoAppearance.AUTO -> null
            TripVideoAppearance.LIGHT -> false
            TripVideoAppearance.DARK -> true
        }
        return when (mapSettings.style) {
            MapStyleOption.CLASSIC -> {
                val dark = darkOverride ?: systemDark
                if (dark) Style.DARK else Style.LIGHT
            }

            MapStyleOption.STANDARD, MapStyleOption.FADED, MapStyleOption.MONOCHROME -> Style.STANDARD
        }
    }

    private suspend fun loadStyleWithTimeout(instance: Snapshotter, timeoutMs: Long): Boolean {
        val result = withTimeoutOrNull(timeoutMs.milliseconds) {
            suspendCancellableCoroutine { cont ->
                instance.setStyleListener(
                    object : SnapshotStyleListener {
                        override fun onDidFinishLoadingStyle(style: Style) {
                            configureLoadedStyle(style)
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onDidFailLoadingStyle(message: String) {
                            if (cont.isActive) cont.resume(false)
                        }
                    },
                )
                instance.setStyleUri(resolvedStyleUri())
            }
        }
        return result == true
    }

    private fun configureLoadedStyle(style: Style) {
        val projectionName = when (mapSettings.projection) {
            MapProjectionOption.GLOBE -> ProjectionName.GLOBE
            MapProjectionOption.MERCATOR -> ProjectionName.MERCATOR
        }
        runCatching {
            style.setProjection(projection(projectionName))
        }

        if (mapSettings.style.isStandard3D) {
            val themeValue = when (mapSettings.style) {
                MapStyleOption.STANDARD, MapStyleOption.CLASSIC -> "default"
                MapStyleOption.FADED -> "faded"
                MapStyleOption.MONOCHROME -> "monochrome"
            }
            val lightPresetValue = when (appearance) {
                TripVideoAppearance.AUTO -> mapSettings.light.resolve(systemDark = systemDark).presetValue
                TripVideoAppearance.LIGHT -> "day"
                TripVideoAppearance.DARK -> "night"
            }
            runCatching {
                style.setStyleImportConfigProperty("basemap", "theme", Value.valueOf(themeValue))
                style.setStyleImportConfigProperty("basemap", "lightPreset", Value.valueOf(lightPresetValue))
                style.setStyleImportConfigProperty("basemap", "show3dObjects", Value.valueOf(mapSettings.showBuildings))
                style.setStyleImportConfigProperty("basemap", "showRoadLabels", Value.valueOf(mapSettings.showRoads))
                style.setStyleImportConfigProperty(
                    "basemap",
                    "showPointOfInterestLabels",
                    Value.valueOf(mapSettings.showPOIs),
                )
                style.setStyleImportConfigProperty(
                    "basemap",
                    "showTransitLabels",
                    Value.valueOf(mapSettings.showTransit),
                )
                style.setStyleImportConfigProperty(
                    "basemap",
                    "showLandmarkIcons",
                    Value.valueOf(mapSettings.showLandmarks),
                )
                style.setStyleImportConfigProperty(
                    "basemap",
                    "showLandmarkIconLabels",
                    Value.valueOf(mapSettings.showLandmarks),
                )
                style.setStyleImportConfigProperty("basemap", "showPedestrianRoads", Value.valueOf(false))
            }
        } else {
            runCatching { MapboxLocalization.localizeClassicStyleLabels(style) }
        }

        addFogLayerIfNeeded(style)
    }

    private fun addFogLayerIfNeeded(style: Style) {
        if (!showFog) return
        runCatching {
            style.addSource(
                geoJsonSource(EXPORT_FOG_SOURCE_ID) {
                    data(FOG_ASSET_URI)
                    maxzoom(FOG_MAX_ZOOM)
                },
            )
            val effectiveDark = appearance.resolveDark(mapIsDark = isMapDark)
            val inkColor = if (effectiveDark) AndroidColor.rgb(242, 242, 239) else AndroidColor.rgb(33, 32, 28)
            val opacityExpr = buildFogOpacityExpression(fogWeights)
            style.addLayer(
                fillLayer(EXPORT_FOG_LAYER_ID, EXPORT_FOG_SOURCE_ID) {
                    fillAntialias(false)
                    fillEmissiveStrength(1.0)
                    fillColor(inkColor)
                    fillOpacity(opacityExpr)
                    if (mapSettings.style.isStandard3D) slot(STANDARD_SLOT_MIDDLE)
                },
            )
        }
    }

    private fun buildCameraOptions(camera: VideoCamera): CameraOptions {
        val ptW = canvasSize.width / PIXEL_RATIO
        val ptH = canvasSize.height / PIXEL_RATIO
        val anchorPtX = camera.anchorX / PIXEL_RATIO
        val anchorPtY = camera.anchorY / PIXEL_RATIO

        val dx = anchorPtX - ptW / 2.0
        val dy = anchorPtY - ptH / 2.0
        val maxPadX = ptW * 0.72
        val maxPadY = ptH * 0.72

        val left = min(maxPadX, max(0.0, dx * 2.0))
        val right = min(maxPadX, max(0.0, -dx * 2.0))
        val top = min(maxPadY, max(0.0, dy * 2.0))
        val bottom = min(maxPadY, max(0.0, -dy * 2.0))

        val coord = camera.coordinate
        val mapboxZoom = max(1.0, camera.zoom - ln(PIXEL_RATIO.toDouble()) / LN_TWO)
        return CameraOptions.Builder()
            .center(Point.fromLngLat(coord.longitude, coord.latitude))
            .padding(EdgeInsets(top, left, bottom, right))
            .zoom(mapboxZoom)
            .bearing(camera.bearing)
            .pitch(camera.pitch)
            .build()
    }

    private suspend fun renderFrameInternal(instance: Snapshotter, request: BasemapFrameRequest): ExternalMapFrame? {
        if (isCancelled || isReleased) return null
        instance.setCamera(buildCameraOptions(request.camera))

        return withTimeoutOrNull(request.timeoutMs.milliseconds) {
            suspendCancellableCoroutine { cont ->
                var projectedPlanned: List<CanvasPoint?> = emptyList()
                var projectedDrawn: List<CanvasPoint?> = emptyList()
                var projectedStops: Map<Int, CanvasPoint> = emptyMap()
                var projectedTip: CanvasPoint? = null
                var projectedLabel: CanvasPoint? = null

                cont.invokeOnCancellation {
                    runCatching { instance.cancel() }
                }

                instance.start(
                    overlayCallback = { overlay ->
                        projectedPlanned = request.plannedRoute.map { project(overlay, it) }
                        projectedDrawn = request.drawnRoute.map { project(overlay, it) }
                        val stopMap = HashMap<Int, CanvasPoint>(request.stops.size)
                        for ((idx, coord) in request.stops) {
                            project(overlay, coord)?.let { stopMap[idx] = it }
                        }
                        projectedStops = stopMap
                        projectedTip = request.activeTip?.let { project(overlay, it) }
                        projectedLabel = request.activePlaceLabel?.let { project(overlay, it) }
                    },
                    resultCallback = { bitmap, _ ->
                        if (!cont.isActive) {
                            bitmap?.recycle()
                            return@start
                        }
                        if (bitmap == null) {
                            cont.resume(null)
                        } else {
                            cont.resume(
                                ExternalMapFrame(
                                    mapBitmap = bitmap,
                                    plannedRoute = projectedPlanned,
                                    drawnRoute = projectedDrawn,
                                    stopPoints = projectedStops,
                                    activeTip = projectedTip,
                                    activePlaceLabel = projectedLabel,
                                ),
                            )
                        }
                    },
                )
            }
        }
    }

    private fun project(overlay: SnapshotOverlay, coord: LatLng): CanvasPoint? {
        val screenCoord = overlay.screenCoordinate(Point.fromLngLat(coord.longitude, coord.latitude))
        val x = screenCoord.x * PIXEL_RATIO
        val y = screenCoord.y * PIXEL_RATIO
        if (!x.isFinite() || !y.isFinite() || abs(x) >= MAX_SCREEN_COORD || abs(y) >= MAX_SCREEN_COORD) {
            return null
        }
        return CanvasPoint(x = x, y = y)
    }

    private fun buildFogOpacityExpression(weights: Map<String, Int>): Expression {
        val litEntries = weights.entries
            .filter { it.value > 0 }
            .sortedBy { it.key }
        if (litEntries.isEmpty()) {
            return literal(FogOfWar.FOG_BASE_OPACITY)
        }
        return Expression.match {
            get("id")
            for ((cityId, weight) in litEntries) {
                literal(cityId)
                literal(FogOfWar.fogOpacity(weight))
            }
            literal(FogOfWar.FOG_BASE_OPACITY)
        }
    }

    private companion object {
        const val PIXEL_RATIO: Float = 2.0f
        const val STYLE_LOAD_TIMEOUT_MS: Long = 8_000L
        const val WARMUP_TIMEOUT_MS: Long = 10_000L
        const val EXPORT_FOG_SOURCE_ID: String = "ourtrips-export-fog"
        const val EXPORT_FOG_LAYER_ID: String = "ourtrips-export-fog"
        const val FOG_ASSET_URI: String = "asset://cities.json"
        const val FOG_MAX_ZOOM: Long = 10L
        const val STANDARD_SLOT_MIDDLE: String = "middle"
        const val MAX_SCREEN_COORD: Double = 14_000.0
        val LN_TWO: Double = ln(2.0)
    }
}
