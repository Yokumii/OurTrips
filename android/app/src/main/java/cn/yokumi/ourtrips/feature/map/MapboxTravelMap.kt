package cn.yokumi.ourtrips.feature.map

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.withScale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.yokumi.ourtrips.core.data.preferences.MapLightOption
import cn.yokumi.ourtrips.core.data.preferences.MapProjectionOption
import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.data.preferences.MapStyleOption
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.geo.FogOfWar
import cn.yokumi.ourtrips.core.geo.GeoMath
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.PlaybackCameraTransition
import cn.yokumi.ourtrips.core.model.PlaybackMapOverlay
import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.ui.tripColorHex
import com.mapbox.android.gestures.MoveGestureDetector
import com.mapbox.android.gestures.RotateGestureDetector
import com.mapbox.android.gestures.ShoveGestureDetector
import com.mapbox.android.gestures.StandardScaleGestureDetector
import com.mapbox.bindgen.Value
import com.mapbox.common.MapboxOptions
import com.mapbox.geojson.Feature
import com.mapbox.geojson.FeatureCollection
import com.mapbox.geojson.LineString
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.MapView
import com.mapbox.maps.RenderedQueryGeometry
import com.mapbox.maps.RenderedQueryOptions
import com.mapbox.maps.Style
import com.mapbox.maps.ViewAnnotationAnchor
import com.mapbox.maps.ViewAnnotationAnchorConfig
import com.mapbox.maps.extension.compose.ComposeMapInitOptions
import com.mapbox.maps.extension.compose.MapEffect
import com.mapbox.maps.extension.compose.MapboxMap
import com.mapbox.maps.extension.compose.MapboxMapComposable
import com.mapbox.maps.extension.compose.animation.viewport.rememberMapViewportState
import com.mapbox.maps.extension.compose.annotation.ViewAnnotation
import com.mapbox.maps.extension.compose.style.MapStyle
import com.mapbox.maps.extension.style.expressions.dsl.generated.eq
import com.mapbox.maps.extension.style.expressions.dsl.generated.get
import com.mapbox.maps.extension.style.expressions.dsl.generated.literal
import com.mapbox.maps.extension.style.expressions.generated.Expression
import com.mapbox.maps.extension.style.layers.addLayer
import com.mapbox.maps.extension.style.layers.generated.FillLayer
import com.mapbox.maps.extension.style.layers.generated.LineLayer
import com.mapbox.maps.extension.style.layers.generated.fillLayer
import com.mapbox.maps.extension.style.layers.generated.lineLayer
import com.mapbox.maps.extension.style.layers.getLayerAs
import com.mapbox.maps.extension.style.layers.properties.generated.LineCap
import com.mapbox.maps.extension.style.layers.properties.generated.LineJoin
import com.mapbox.maps.extension.style.layers.properties.generated.ProjectionName
import com.mapbox.maps.extension.style.projection.generated.projection
import com.mapbox.maps.extension.style.projection.generated.setProjection
import com.mapbox.maps.extension.style.sources.addSource
import com.mapbox.maps.extension.style.sources.generated.GeoJsonSource
import com.mapbox.maps.extension.style.sources.generated.geoJsonSource
import com.mapbox.maps.extension.style.sources.getSourceAs
import com.mapbox.maps.plugin.animation.MapAnimationOptions
import com.mapbox.maps.plugin.animation.easeTo
import com.mapbox.maps.plugin.attribution.attribution
import com.mapbox.maps.plugin.gestures.OnMoveListener
import com.mapbox.maps.plugin.gestures.OnRotateListener
import com.mapbox.maps.plugin.gestures.OnScaleListener
import com.mapbox.maps.plugin.gestures.OnShoveListener
import com.mapbox.maps.plugin.gestures.gestures
import com.mapbox.maps.plugin.locationcomponent.createDefault2DPuck
import com.mapbox.maps.plugin.locationcomponent.location
import com.mapbox.maps.viewannotation.geometry
import com.mapbox.maps.viewannotation.viewAnnotationOptions
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val FOG_SOURCE_ID = "ourtrips-fog"
private const val FOG_LAYER_ID = "ourtrips-fog"
private const val FOG_ASSET_URI = "asset://cities.json"
private const val FOG_MAX_ZOOM = 10L
private const val ROUTES_SOURCE_ID = "ourtrips-routes"
private const val ROUTES_SOLID_LAYER_ID = "ourtrips-routes-solid"
private const val ROUTES_DASHED_LAYER_ID = "ourtrips-routes-dashed"
private const val STANDARD_SLOT_MIDDLE = "middle"
private const val LIGHT_TICK_INTERVAL_MS = 60_000L
private const val PITCH_EASE_DURATION_MS = 450L
private const val CAMERA_EASE_DURATION_MS = 650L
private const val PLACE_CAMERA_EASE_DURATION_MS = 600L
private const val PLAYBACK_SLIDE_CAMERA_DURATION_MS = 650L
private const val PLAYBACK_FOLLOW_CAMERA_DURATION_MS = 250L
private const val PLAYBACK_LABEL_OFFSET_DP = 16.0
private const val FIRST_FRAME_FADE_OUT_MS = 220
private const val FIRST_FRAME_FALLBACK_TIMEOUT_MS = 2_500L

/**
 * Mapbox Maps SDK v11 Compose 地图宿主，全面对齐 iOS `MapboxTravelMapView`：
 * - Standard 3D 样式（标准 / 淡雅 / 单色）与 Classic 2D 样式
 * - 6 种光照预设（跟随主题 / 按时间每分钟刷新 / 白天 / 黎明 / 黄昏 / 夜晚）
 * - 5 个 Standard 图层开关（3D 建筑、道路名称、商铺与场所、交通站点、地标图标）
 * - 随缩放自动倾斜（尊重双指手动仰角手势）与地球 / 平面投影切换
 * - 城市级迷雾图层（`asset://cities.json`）、实虚旅程路线与点击命中
 * - 照片相框 / 分类圆标地点标记（`ViewAnnotation`）与按需 2D 定位蓝点
 */
// Mapbox Compose 11.x 在 Kotlin 2.2 K2 下的已知 @ComposableTarget 检查误报（mapbox-maps-android#2720）。
@Suppress("COMPOSE_APPLIER_CALL_MISMATCH")
@Composable
internal fun MapboxTravelMap(
    spaceKey: String,
    mapboxToken: String,
    places: List<PlaceDTO>,
    trips: List<TripDTO>,
    moments: List<MomentDTO>,
    selectedYear: Int?,
    availableYears: List<Int>,
    settings: MapSettings,
    fogWeights: Map<String, Int>,
    showUserLocationPuck: Boolean,
    telemetryEnabled: Boolean,
    onTelemetryStateRead: (Boolean) -> Unit,
    selectedPlaceId: String?,
    selectedTripId: String?,
    cameraRequest: MapCameraRequest?,
    onSelectPlace: (String) -> Unit,
    onSelectTrip: (String) -> Unit,
    modifier: Modifier = Modifier,
    topChromeInset: Dp = 0.dp,
    bottomChromeInset: Dp = 0.dp,
    isPickingCoordinate: Boolean = false,
    onPickCoordinate: ((LatLng) -> Unit)? = null,
    playbackOverlayFlow: StateFlow<PlaybackMapOverlay?> = EmptyPlaybackOverlayFlow,
    playbackBottomInsetDpFlow: StateFlow<Float> = DefaultPlaybackBottomInsetFlow,
    screenshotRequestRevision: Int = 0,
    onScreenshotCaptured: ((Bitmap?) -> Unit)? = null,
) {
    // 必须在 MapView 初始化前写入运行期公开令牌与本地化设置（对齐 iOS `MapboxOptions.accessToken`）。
    MapboxLocalization.configureIfNeeded()
    if (MapboxOptions.accessToken != mapboxToken) {
        MapboxOptions.accessToken = mapboxToken
    }

    val isPlaybackActiveFlow = remember(playbackOverlayFlow) {
        playbackOverlayFlow.map { it != null }.distinctUntilChanged()
    }
    val isPlaybackActive by isPlaybackActiveFlow.collectAsStateWithLifecycle(initialValue = false)

    val systemDark = isSystemInDarkTheme()
    val latestIsPicking by rememberUpdatedState(isPickingCoordinate)
    val latestOnPickCoordinate by rememberUpdatedState(onPickCoordinate)
    val latestOnScreenshotCaptured by rememberUpdatedState(onScreenshotCaptured)
    val latestHasPlayback by rememberUpdatedState(isPlaybackActive)
    var clockHour by remember { mutableIntStateOf(MapSettings.currentHourOfDay()) }
    LaunchedEffect(settings.light == MapLightOption.TIME) {
        if (settings.light != MapLightOption.TIME) return@LaunchedEffect
        clockHour = MapSettings.currentHourOfDay()
        while (true) {
            delay(LIGHT_TICK_INTERVAL_MS.milliseconds)
            clockHour = MapSettings.currentHourOfDay()
        }
    }

    val isMapDark = settings.isMapDark(systemDark = systemDark, hourOfDay = clockHour)
    val styleUri = remember(settings.style, systemDark) {
        when (settings.style) {
            MapStyleOption.CLASSIC -> if (systemDark) Style.DARK else Style.LIGHT
            MapStyleOption.STANDARD, MapStyleOption.FADED, MapStyleOption.MONOCHROME -> Style.STANDARD
        }
    }

    val filteredTrips = remember(trips, selectedYear) {
        if (selectedYear == null) trips else trips.filter { it.coversYear(selectedYear) }
    }
    val visibleTrips = remember(trips, filteredTrips, settings.showRoutes, selectedTripId) {
        when {
            settings.showRoutes -> filteredTrips
            selectedTripId != null -> trips.filter { it.id == selectedTripId }
            else -> emptyList()
        }
    }
    val visiblePlaces = remember(places, trips, selectedTripId) {
        if (selectedTripId == null) {
            places
        } else {
            val allowedIds = trips.firstOrNull { it.id == selectedTripId }?.placeIds?.toSet().orEmpty()
            if (allowedIds.isEmpty()) places else places.filter { it.id in allowedIds }
        }
    }
    val activePlaceIds = remember(places, moments, filteredTrips, selectedYear) {
        if (selectedYear == null) {
            places.mapTo(HashSet()) { it.id }
        } else {
            buildSet {
                for (moment in moments) {
                    if (moment.year == selectedYear) moment.placeId?.let(::add)
                }
                for (trip in filteredTrips) {
                    addAll(trip.placeIds)
                }
            }
        }
    }
    val coverMediaByPlace = remember(moments) {
        buildMap<String, MediaDTO> {
            for (moment in moments) {
                val placeId = moment.placeId ?: continue
                if (placeId !in this) {
                    moment.media.firstOrNull()?.let { put(placeId, it) }
                }
            }
        }
    }
    val momentCountByPlace = remember(moments) {
        buildMap<String, Int> {
            for (moment in moments) {
                val placeId = moment.placeId ?: continue
                put(placeId, (this[placeId] ?: 0) + 1)
            }
        }
    }

    val routeFeatureCollection = remember(visibleTrips, selectedTripId, availableYears, isPlaybackActive) {
        if (isPlaybackActive) {
            FeatureCollection.fromFeatures(emptyList())
        } else {
            buildRouteFeatureCollection(
                visibleTrips = visibleTrips,
                focusedTripId = selectedTripId,
                availableYears = availableYears,
            )
        }
    }

    val density = LocalDensity.current
    var mapSize by remember { mutableStateOf(IntSize.Zero) }
    var pitchedByHand by remember { mutableStateOf(false) }
    var playbackCameraReleased by remember { mutableStateOf(false) }
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }
    var styleReadyRevision by remember { mutableIntStateOf(0) }
    var isFirstFrameReady by remember { mutableStateOf(false) }
    var initializedSpaceKey by remember { mutableStateOf<String?>(null) }

    val latestSettings by rememberUpdatedState(settings)
    val latestPitchedByHand by rememberUpdatedState(pitchedByHand)
    val latestOnSelectTrip by rememberUpdatedState(onSelectTrip)

    val mapViewportState = rememberMapViewportState {
        setCameraOptions {
            center(
                Point.fromLngLat(MapboxCameraMath.DEFAULT_CENTER.longitude, MapboxCameraMath.DEFAULT_CENTER.latitude),
            )
            zoom(MapboxCameraMath.DEFAULT_ZOOM)
            bearing(0.0)
            pitch(0.0)
        }
    }

    fun applyCamera(spec: MapboxCameraSpec, animated: Boolean, durationMs: Long = CAMERA_EASE_DURATION_MS) {
        val options = CameraOptions.Builder()
            .center(Point.fromLngLat(spec.center.longitude, spec.center.latitude))
            .zoom(spec.zoom)
            .bearing(spec.bearing)
            .pitch(spec.pitch)
            .build()
        val mapView = mapViewRef
        if (animated && mapView != null) {
            mapView.mapboxMap.easeTo(
                options,
                MapAnimationOptions.mapAnimationOptions { duration(durationMs) },
            )
        } else if (mapView != null) {
            mapView.mapboxMap.setCamera(options)
        } else {
            mapViewportState.setCameraOptions(options)
        }
    }

    fun easePitchForCurrentZoom(mapView: MapView?) {
        val map = mapView?.mapboxMap ?: return
        val state = map.cameraState
        val targetPitch = latestSettings.targetPitch(state.zoom)
        if (abs(state.pitch - targetPitch) <= 0.5) return
        map.easeTo(
            CameraOptions.Builder().pitch(targetPitch).build(),
            MapAnimationOptions.mapAnimationOptions { duration(PITCH_EASE_DURATION_MS) },
        )
    }

    fun fitInitialCamera(animated: Boolean) {
        val targetPlaces = if (selectedYear != null) {
            places.filter { it.id in activePlaceIds }.ifEmpty { places }
        } else {
            places
        }
        val coords = targetPlaces.map { LatLng(it.latitude, it.longitude) }
        val widthDp = with(density) { mapSize.width.toDp().value.toDouble() }
        val heightDp = with(density) { mapSize.height.toDp().value.toDouble() }
        val spec = MapboxCameraMath.fittedCamera(
            coords = coords,
            widthDp = widthDp,
            heightDp = heightDp,
            bottomInsetDp = 120.0,
            maxZoom = MapboxCameraMath.INITIAL_FIT_MAX_ZOOM,
            pitchForZoom = latestSettings::targetPitch,
        )
        applyCamera(spec = spec, animated = animated)
    }

    // 首次就绪或切换空间时适配初始相机。
    LaunchedEffect(spaceKey, mapSize, mapViewRef != null) {
        if (mapViewRef == null || mapSize.width <= 0 || mapSize.height <= 0) return@LaunchedEffect
        if (initializedSpaceKey == spaceKey) return@LaunchedEffect
        initializedSpaceKey = spaceKey
        pitchedByHand = false
        if (cameraRequest != null && cameraRequest.revision > 0) {
            applyCameraTarget(
                target = cameraRequest.target,
                widthDp = with(density) { mapSize.width.toDp().value.toDouble() },
                heightDp = with(density) { mapSize.height.toDp().value.toDouble() },
                pitchForZoom = latestSettings::targetPitch,
                onFitAll = { fitInitialCamera(animated = false) },
                onApply = { spec, durationMs -> applyCamera(spec, animated = false, durationMs = durationMs) },
            )
        } else {
            fitInitialCamera(animated = false)
        }
    }

    // 响应外部相机指令（聚焦地点 / 适配旅程范围 / 定位当前位置 / 回到初始视图）。
    LaunchedEffect(cameraRequest?.revision) {
        val request = cameraRequest ?: return@LaunchedEffect
        if (request.revision <= 0 || mapViewRef == null || latestHasPlayback) return@LaunchedEffect
        if (request.target is MapCameraTarget.FitAll) {
            pitchedByHand = false
        }
        applyCameraTarget(
            target = request.target,
            widthDp = with(density) { mapSize.width.toDp().value.toDouble() },
            heightDp = with(density) { mapSize.height.toDp().value.toDouble() },
            pitchForZoom = latestSettings::targetPitch,
            onFitAll = { fitInitialCamera(animated = true) },
            onApply = { spec, durationMs -> applyCamera(spec, animated = true, durationMs = durationMs) },
        )
    }

    // 统一响应回放相机事件与实测底部留白：直接收集高频流并按 revision/留白阈值去重，避免触发 MapboxTravelMap 整树重组；
    // 切页/模式切换强制恢复自动跟随并执行长缓动，行驶跟拍与卡片高度微调则尊重用户手动拖拽。
    LaunchedEffect(playbackOverlayFlow, playbackBottomInsetDpFlow, mapViewRef, mapSize) {
        if (mapViewRef == null || mapSize.width <= 0 || mapSize.height <= 0) return@LaunchedEffect
        var lastAppliedRevision: Int? = null
        var lastAppliedInsetDp: Float? = null
        combine(playbackOverlayFlow, playbackBottomInsetDpFlow) { overlay, insetDp ->
            overlay to insetDp
        }.collect { (overlay, insetDp) ->
            if (overlay == null) {
                lastAppliedRevision = null
                lastAppliedInsetDp = null
                return@collect
            }
            val event = overlay.cameraEvent
            val revisionChanged = event.revision != lastAppliedRevision
            val insetChanged = lastAppliedInsetDp == null || abs(insetDp - lastAppliedInsetDp!!) >= 2f
            if (!revisionChanged && !insetChanged) return@collect
            val durationMs = if (revisionChanged) {
                when (event.transition) {
                    PlaybackCameraTransition.SLIDE_CHANGE -> {
                        playbackCameraReleased = false
                        PLAYBACK_SLIDE_CAMERA_DURATION_MS
                    }

                    PlaybackCameraTransition.FOLLOW_TICK -> {
                        if (playbackCameraReleased) return@collect
                        PLAYBACK_FOLLOW_CAMERA_DURATION_MS
                    }
                }
            } else {
                if (playbackCameraReleased) return@collect
                PLAYBACK_FOLLOW_CAMERA_DURATION_MS
            }
            lastAppliedRevision = event.revision
            lastAppliedInsetDp = insetDp
            val spec = MapboxCameraMath.playbackCamera(
                overlay = overlay,
                widthDp = with(density) { mapSize.width.toDp().value.toDouble() },
                heightDp = with(density) { mapSize.height.toDp().value.toDouble() },
                bottomInsetDp = insetDp.toDouble(),
                pitchForZoom = latestSettings::targetPitch,
            )
            applyCamera(spec = spec, animated = true, durationMs = durationMs)
        }
    }

    // 增量同步逐站回放图层（规划虚线 / 已行进实线 / 三态站点圆点）：
    // 直接在协程中消费高频帧并通过引用追踪器短路静态图层，避免每帧重组或全量重传 GeoJSON。
    val playbackLayerTracker = remember { MapboxPlaybackLayerTracker() }
    LaunchedEffect(playbackOverlayFlow, mapViewRef, styleReadyRevision, isMapDark, settings.style) {
        val mapView = mapViewRef ?: return@LaunchedEffect
        val isStandard3D = settings.style.isStandard3D
        playbackOverlayFlow.collect { overlay ->
            mapView.mapboxMap.getStyle { style ->
                syncMapboxPlaybackLayers(
                    style = style,
                    styleRevision = styleReadyRevision,
                    overlay = overlay,
                    isMapDark = isMapDark,
                    isStandard3D = isStandard3D,
                    tracker = playbackLayerTracker,
                )
            }
        }
    }

    // 切换自动倾斜开关或底图样式时重置手动俯仰标记并调整俯仰角。
    LaunchedEffect(settings.autoTilt, settings.style) {
        pitchedByHand = false
        easePitchForCurrentZoom(mapViewRef)
    }

    // 响应地图截图请求：调用 Mapbox 原生截屏并合成可见地点标记。
    LaunchedEffect(screenshotRequestRevision) {
        if (screenshotRequestRevision <= 0) return@LaunchedEffect
        val mapView = mapViewRef
        if (mapView == null) {
            latestOnScreenshotCaptured?.invoke(null)
            return@LaunchedEffect
        }
        mapView.snapshot { glBitmap ->
            val composed = glBitmap?.let { compositeMapViewAnnotations(mapView, it) }
            latestOnScreenshotCaptured?.invoke(composed)
        }
    }

    // 首次加载兜底超时：弱网或离线时避免主题色遮罩长时间停留。
    LaunchedEffect(mapViewRef != null) {
        if (mapViewRef == null || isFirstFrameReady) return@LaunchedEffect
        delay(FIRST_FRAME_FALLBACK_TIMEOUT_MS.milliseconds)
        isFirstFrameReady = true
    }

    DisposableEffect(mapViewRef) {
        val mapView = mapViewRef ?: return@DisposableEffect onDispose {}
        var hasStyleLoaded = false
        val styleLoadedCancelable = mapView.mapboxMap.subscribeStyleLoaded {
            hasStyleLoaded = true
            styleReadyRevision += 1
        }
        val mapLoadedCancelable = mapView.mapboxMap.subscribeMapLoaded {
            isFirstFrameReady = true
        }
        val frameFinishedCancelable = mapView.mapboxMap.subscribeRenderFrameFinished {
            if (hasStyleLoaded && !isFirstFrameReady) {
                isFirstFrameReady = true
            }
        }
        val shoveListener = object : OnShoveListener {
            override fun onShoveBegin(detector: ShoveGestureDetector) {
                pitchedByHand = true
                if (latestHasPlayback) playbackCameraReleased = true
            }

            override fun onShove(detector: ShoveGestureDetector) = Unit

            override fun onShoveEnd(detector: ShoveGestureDetector) = Unit
        }
        val moveListener = object : OnMoveListener {
            override fun onMoveBegin(detector: MoveGestureDetector) {
                if (latestHasPlayback) playbackCameraReleased = true
            }

            override fun onMove(detector: MoveGestureDetector): Boolean = false

            override fun onMoveEnd(detector: MoveGestureDetector) = Unit
        }
        val rotateListener = object : OnRotateListener {
            override fun onRotateBegin(detector: RotateGestureDetector) {
                if (latestHasPlayback) playbackCameraReleased = true
            }

            override fun onRotate(detector: RotateGestureDetector) = Unit

            override fun onRotateEnd(detector: RotateGestureDetector) = Unit
        }
        val scaleListener = object : OnScaleListener {
            override fun onScaleBegin(detector: StandardScaleGestureDetector) {
                if (latestHasPlayback) playbackCameraReleased = true
            }

            override fun onScale(detector: StandardScaleGestureDetector) = Unit

            override fun onScaleEnd(detector: StandardScaleGestureDetector) {
                if (!latestPitchedByHand &&
                    !latestHasPlayback &&
                    latestSettings.style.isStandard3D &&
                    latestSettings.autoTilt
                ) {
                    easePitchForCurrentZoom(mapView)
                }
            }
        }
        mapView.gestures.addOnShoveListener(shoveListener)
        mapView.gestures.addOnMoveListener(moveListener)
        mapView.gestures.addOnRotateListener(rotateListener)
        mapView.gestures.addOnScaleListener(scaleListener)
        onDispose {
            styleLoadedCancelable.cancel()
            mapLoadedCancelable.cancel()
            frameFinishedCancelable.cancel()
            mapView.gestures.removeOnShoveListener(shoveListener)
            mapView.gestures.removeOnMoveListener(moveListener)
            mapView.gestures.removeOnRotateListener(rotateListener)
            mapView.gestures.removeOnScaleListener(scaleListener)
        }
    }

    val composeMapInitOptions = remember(density) {
        // 使用 TextureView 避免 SurfaceView 初始化挖洞黑屏以及与上层 Compose Tab 转场叠层时的 z-order 闪烁。
        ComposeMapInitOptions(
            pixelRatio = density.density,
            textureView = true,
        )
    }

    OurTripsTheme(darkTheme = isMapDark) {
        val canvasBackground = MaterialTheme.colorScheme.background
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(canvasBackground)
                .onSizeChanged { mapSize = it },
        ) {
            MapboxMap(
                modifier = Modifier.fillMaxSize(),
                composeMapInitOptions = composeMapInitOptions,
                compass = {
                    Compass(
                        alignment = Alignment.TopEnd,
                        contentPadding = PaddingValues(end = 14.dp, top = topChromeInset + 10.dp),
                    )
                },
                scaleBar = {
                    ScaleBar(
                        alignment = Alignment.TopStart,
                        contentPadding = PaddingValues(start = 14.dp, top = topChromeInset + 10.dp),
                    )
                },
                logo = {
                    Logo(
                        alignment = Alignment.BottomStart,
                        contentPadding = PaddingValues(start = 14.dp, bottom = bottomChromeInset + 8.dp),
                    )
                },
                attribution = {
                    // 画布上隐藏默认归属图标（对齐 iOS），归属信息与遥测开关统一放入地图设置面板。
                },
                mapViewportState = mapViewportState,
                onMapClickListener = { point ->
                    if (latestIsPicking) {
                        latestOnPickCoordinate?.invoke(
                            LatLng(latitude = point.latitude(), longitude = point.longitude()),
                        )
                        return@MapboxMap true
                    }
                    if (latestHasPlayback) return@MapboxMap false
                    val mapView = mapViewRef ?: return@MapboxMap false
                    val pixel = mapView.mapboxMap.pixelForCoordinate(point)
                    mapView.mapboxMap.queryRenderedFeatures(
                        RenderedQueryGeometry(pixel),
                        RenderedQueryOptions(listOf(ROUTES_SOLID_LAYER_ID, ROUTES_DASHED_LAYER_ID), null),
                    ) { expected ->
                        val hitTripId = expected.value
                            ?.firstOrNull()
                            ?.queriedFeature
                            ?.feature
                            ?.getStringProperty("tripId")
                        if (!hitTripId.isNullOrEmpty()) {
                            latestOnSelectTrip(hitTripId)
                        }
                    }
                    false
                },
                style = { MapStyle(style = styleUri) },
            ) {
                // 绑定 MapView 引用并读取初始遥测状态。
                MapEffect(Unit) { mapView ->
                    mapViewRef = mapView
                    runCatching {
                        val telemetry = mapView.attribution.getMapAttributionDelegate().telemetry()
                        onTelemetryStateRead(telemetry.userTelemetryRequestState)
                    }
                }

                // 同步 Standard 样式配置 / Classic 标签中文化 / 投影模式。
                MapEffect(
                    styleReadyRevision,
                    styleUri,
                    settings.style,
                    settings.light,
                    clockHour,
                    systemDark,
                    settings.showBuildings,
                    settings.showRoads,
                    settings.showPOIs,
                    settings.showTransit,
                    settings.showLandmarks,
                    settings.projection,
                ) { mapView ->
                    mapView.mapboxMap.getStyle { style ->
                        applyBasemapConfig(
                            style = style,
                            settings = settings,
                            systemDark = systemDark,
                            clockHour = clockHour,
                        )
                    }
                }

                // 同步城市级迷雾图层（`ourtrips-fog`）。
                MapEffect(styleReadyRevision, settings.showFog, fogWeights, isMapDark, settings.style) { mapView ->
                    mapView.mapboxMap.getStyle { style ->
                        syncFogLayer(
                            style = style,
                            showFog = settings.showFog,
                            fogWeights = fogWeights,
                            isMapDark = isMapDark,
                            isStandard3D = settings.style.isStandard3D,
                        )
                    }
                }

                // 同步旅程路线图层（`ourtrips-routes-solid` / `ourtrips-routes-dashed`）。
                MapEffect(styleReadyRevision, routeFeatureCollection, settings.style) { mapView ->
                    mapView.mapboxMap.getStyle { style ->
                        syncRouteLayers(
                            style = style,
                            featureCollection = routeFeatureCollection,
                            isStandard3D = settings.style.isStandard3D,
                        )
                    }
                }

                // 同步用户 2D 定位蓝点（按需开启，回放期间隐藏）。
                val effectiveShowPuck = showUserLocationPuck && !isPlaybackActive
                MapEffect(effectiveShowPuck) { mapView ->
                    mapView.location.updateSettings {
                        enabled = effectiveShowPuck
                        pulsingEnabled = effectiveShowPuck
                        puckBearingEnabled = true
                        if (effectiveShowPuck) {
                            locationPuck = createDefault2DPuck(withBearing = true)
                        }
                    }
                }

                // 同步 Mapbox 遥测开关状态。
                MapEffect(telemetryEnabled) { mapView ->
                    runCatching {
                        mapView.attribution
                            .getMapAttributionDelegate()
                            .telemetry().userTelemetryRequestState = telemetryEnabled
                    }
                }

                if (isPlaybackActive) {
                    MapboxPlaybackVehicleAnnotation(playbackOverlayFlow = playbackOverlayFlow)
                    MapboxPlaybackLabelAnnotation(
                        playbackOverlayFlow = playbackOverlayFlow,
                        isMapDark = isMapDark,
                    )
                } else {
                    // 渲染地点标记（照片相框 / 分类圆标 + 年份色点 + 记录数徽章 + 名称标签）。
                    for (place in visiblePlaces) {
                        key(place.id) {
                            val isDimmed = selectedYear != null && place.id !in activePlaceIds
                            val accentColor = placeYearColor(
                                placeId = place.id,
                                moments = moments,
                                trips = trips,
                                allYears = availableYears,
                                selectedYear = selectedYear,
                            )
                            ViewAnnotation(
                                options = viewAnnotationOptions {
                                    geometry(Point.fromLngLat(place.longitude, place.latitude))
                                    allowOverlap(true)
                                    allowOverlapWithPuck(true)
                                    variableAnchors(
                                        listOf(
                                            ViewAnnotationAnchorConfig.Builder()
                                                .anchor(ViewAnnotationAnchor.BOTTOM)
                                                .build(),
                                        ),
                                    )
                                },
                            ) {
                                OurTripsTheme(darkTheme = isMapDark) {
                                    PlacePin(
                                        place = place,
                                        coverMedia = coverMediaByPlace[place.id],
                                        momentCount = momentCountByPlace[place.id] ?: 0,
                                        accentColor = accentColor,
                                        isSelected = selectedPlaceId == place.id,
                                        isDimmed = isDimmed,
                                        onClick = { onSelectPlace(place.id) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 首帧渲染完成前覆盖与底图明暗一致的暖纸/炭墨画布，避免冷启动首帧闪烁。
            AnimatedVisibility(
                visible = !isFirstFrameReady,
                exit = fadeOut(tween(FIRST_FRAME_FADE_OUT_MS)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(canvasBackground),
                )
            }
        }
    }
}

private data class PlaybackVehicleHeadState(val tip: LatLng, val mode: RouteMode, val colorHex: String)

@Suppress("COMPOSE_APPLIER_CALL_MISMATCH")
@Composable
@MapboxMapComposable
private fun MapboxPlaybackVehicleAnnotation(playbackOverlayFlow: StateFlow<PlaybackMapOverlay?>) {
    val headStateFlow = remember(playbackOverlayFlow) {
        playbackOverlayFlow
            .map { overlay ->
                val tip = overlay?.activeTip ?: return@map null
                PlaybackVehicleHeadState(
                    tip = tip,
                    mode = overlay.activeMode,
                    colorHex = overlay.tripColorHex,
                )
            }
            .distinctUntilChanged()
    }
    val headState by headStateFlow.collectAsStateWithLifecycle(initialValue = null)
    val head = headState ?: return

    key("playback-tip") {
        ViewAnnotation(
            options = viewAnnotationOptions {
                geometry(Point.fromLngLat(head.tip.longitude, head.tip.latitude))
                allowOverlap(true)
                allowOverlapWithPuck(true)
                variableAnchors(
                    listOf(
                        ViewAnnotationAnchorConfig.Builder()
                            .anchor(ViewAnnotationAnchor.CENTER)
                            .build(),
                    ),
                )
            },
        ) {
            PlaybackVehicleHeadBadge(
                mode = head.mode,
                colorHex = head.colorHex,
            )
        }
    }
}

@Suppress("COMPOSE_APPLIER_CALL_MISMATCH")
@Composable
@MapboxMapComposable
private fun MapboxPlaybackLabelAnnotation(playbackOverlayFlow: StateFlow<PlaybackMapOverlay?>, isMapDark: Boolean) {
    val density = LocalDensity.current
    val labelFlow = remember(playbackOverlayFlow) {
        playbackOverlayFlow.map { it?.activeStopLabel }.distinctUntilChanged()
    }
    val label by labelFlow.collectAsStateWithLifecycle(initialValue = null)
    val currentLabel = label ?: return

    key("playback-label") {
        val offsetPx = PLAYBACK_LABEL_OFFSET_DP * density.density
        ViewAnnotation(
            options = viewAnnotationOptions {
                geometry(Point.fromLngLat(currentLabel.coordinate.longitude, currentLabel.coordinate.latitude))
                allowOverlap(true)
                allowOverlapWithPuck(true)
                variableAnchors(
                    listOf(
                        ViewAnnotationAnchorConfig.Builder()
                            .anchor(ViewAnnotationAnchor.BOTTOM)
                            .offsetY(offsetPx)
                            .build(),
                    ),
                )
            },
        ) {
            OurTripsTheme(darkTheme = isMapDark) {
                PlaybackPlaceLabelPill(text = currentLabel.text)
            }
        }
    }
}

private fun applyCameraTarget(
    target: MapCameraTarget,
    widthDp: Double,
    heightDp: Double,
    pitchForZoom: (Double) -> Double,
    onFitAll: () -> Unit,
    onApply: (MapboxCameraSpec, Long) -> Unit,
) {
    when (target) {
        is MapCameraTarget.Place -> {
            val zoom = MapboxCameraMath.PLACE_FOCUS_ZOOM
            onApply(
                MapboxCameraSpec(center = target.target, zoom = zoom, pitch = pitchForZoom(zoom)),
                PLACE_CAMERA_EASE_DURATION_MS,
            )
        }

        is MapCameraTarget.RouteBounds -> {
            if (target.points.isEmpty()) return
            val bottomInset = kotlin.math.max(200.0, heightDp * 0.34)
            val spec = MapboxCameraMath.fittedCamera(
                coords = target.points,
                widthDp = widthDp,
                heightDp = heightDp,
                bottomInsetDp = bottomInset,
                maxZoom = MapboxCameraMath.ROUTE_FIT_MAX_ZOOM,
                pitchForZoom = pitchForZoom,
            )
            onApply(spec, CAMERA_EASE_DURATION_MS)
        }

        is MapCameraTarget.UserLocation -> {
            val zoom = MapboxCameraMath.USER_LOCATION_ZOOM
            onApply(
                MapboxCameraSpec(center = target.target, zoom = zoom, pitch = pitchForZoom(zoom)),
                CAMERA_EASE_DURATION_MS,
            )
        }

        MapCameraTarget.FitAll -> onFitAll()
    }
}

private fun applyBasemapConfig(style: Style, settings: MapSettings, systemDark: Boolean, clockHour: Int) {
    val projectionName = when (settings.projection) {
        MapProjectionOption.GLOBE -> ProjectionName.GLOBE
        MapProjectionOption.MERCATOR -> ProjectionName.MERCATOR
    }
    style.setProjection(projection(projectionName))

    if (settings.style.isStandard3D) {
        val themeValue = when (settings.style) {
            MapStyleOption.STANDARD -> "default"
            MapStyleOption.FADED -> "faded"
            MapStyleOption.MONOCHROME -> "monochrome"
            MapStyleOption.CLASSIC -> "default"
        }
        val lightPresetValue = settings.light.resolve(systemDark = systemDark, hourOfDay = clockHour).presetValue
        style.setStyleImportConfigProperty("basemap", "theme", Value.valueOf(themeValue))
        style.setStyleImportConfigProperty("basemap", "lightPreset", Value.valueOf(lightPresetValue))
        style.setStyleImportConfigProperty("basemap", "show3dObjects", Value.valueOf(settings.showBuildings))
        style.setStyleImportConfigProperty("basemap", "showRoadLabels", Value.valueOf(settings.showRoads))
        style.setStyleImportConfigProperty("basemap", "showPointOfInterestLabels", Value.valueOf(settings.showPOIs))
        style.setStyleImportConfigProperty("basemap", "showTransitLabels", Value.valueOf(settings.showTransit))
        style.setStyleImportConfigProperty("basemap", "showLandmarkIcons", Value.valueOf(settings.showLandmarks))
        style.setStyleImportConfigProperty(
            "basemap",
            "showLandmarkIconLabels",
            Value.valueOf(settings.showLandmarks),
        )
        style.setStyleImportConfigProperty("basemap", "showPedestrianRoads", Value.valueOf(false))
    } else {
        MapboxLocalization.localizeClassicStyleLabels(style)
    }
}

private fun syncFogLayer(
    style: Style,
    showFog: Boolean,
    fogWeights: Map<String, Int>,
    isMapDark: Boolean,
    isStandard3D: Boolean,
) {
    if (!showFog) {
        if (style.styleLayerExists(FOG_LAYER_ID)) style.removeStyleLayer(FOG_LAYER_ID)
        if (style.styleSourceExists(FOG_SOURCE_ID)) style.removeStyleSource(FOG_SOURCE_ID)
        return
    }

    if (!style.styleSourceExists(FOG_SOURCE_ID)) {
        style.addSource(
            geoJsonSource(FOG_SOURCE_ID) {
                data(FOG_ASSET_URI)
                maxzoom(FOG_MAX_ZOOM)
            },
        )
    }

    val inkColor = if (isMapDark) AndroidColor.rgb(242, 242, 239) else AndroidColor.rgb(33, 32, 28)
    val opacityExpr = buildFogOpacityExpression(fogWeights)
    val existing = style.getLayerAs<FillLayer>(FOG_LAYER_ID)
    if (existing != null) {
        existing.fillColor(inkColor)
        existing.fillOpacity(opacityExpr)
    } else {
        style.addLayer(
            fillLayer(FOG_LAYER_ID, FOG_SOURCE_ID) {
                fillAntialias(false)
                fillEmissiveStrength(1.0)
                fillColor(inkColor)
                fillOpacity(opacityExpr)
                if (isStandard3D) slot(STANDARD_SLOT_MIDDLE)
            },
        )
    }
}

private fun buildFogOpacityExpression(fogWeights: Map<String, Int>): Expression {
    val litEntries = fogWeights.entries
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

private fun syncRouteLayers(style: Style, featureCollection: FeatureCollection, isStandard3D: Boolean) {
    val existingSource = style.getSourceAs<GeoJsonSource>(ROUTES_SOURCE_ID)
    if (existingSource != null) {
        existingSource.featureCollection(featureCollection)
    } else {
        style.addSource(
            geoJsonSource(ROUTES_SOURCE_ID) {
                featureCollection(featureCollection)
            },
        )
    }

    if (style.getLayerAs<LineLayer>(ROUTES_SOLID_LAYER_ID) == null) {
        style.addLayer(
            lineLayer(ROUTES_SOLID_LAYER_ID, ROUTES_SOURCE_ID) {
                filter(
                    eq {
                        get("dashed")
                        literal(0)
                    },
                )
                lineCap(LineCap.ROUND)
                lineJoin(LineJoin.ROUND)
                lineColor(get("color"))
                lineWidth(get("width"))
                lineOpacity(get("opacity"))
                if (isStandard3D) slot(STANDARD_SLOT_MIDDLE)
            },
        )
    }

    if (style.getLayerAs<LineLayer>(ROUTES_DASHED_LAYER_ID) == null) {
        style.addLayer(
            lineLayer(ROUTES_DASHED_LAYER_ID, ROUTES_SOURCE_ID) {
                filter(
                    eq {
                        get("dashed")
                        literal(1)
                    },
                )
                lineCap(LineCap.ROUND)
                lineJoin(LineJoin.ROUND)
                lineColor(get("color"))
                lineWidth(get("width"))
                lineOpacity(get("opacity"))
                lineDasharray(listOf(2.5, 2.5))
                if (isStandard3D) slot(STANDARD_SLOT_MIDDLE)
            },
        )
    }
}

internal fun buildRouteFeatureCollection(
    visibleTrips: List<TripDTO>,
    focusedTripId: String?,
    availableYears: List<Int>,
): FeatureCollection {
    val features = mutableListOf<Feature>()
    for (trip in visibleTrips) {
        val colorHex = tripColorHex(trip, availableYears)
        val isFocused = focusedTripId == null || focusedTripId == trip.id
        for (segment in trip.segments) {
            val coords = GeoMath.coordinates(segment)
            if (coords.size < 2) continue
            val isDashed = segment.straight || segment.mode == RouteMode.PLANE || segment.mode == RouteMode.FERRY
            val width = if (isFocused) (if (isDashed) 2.4 else 3.6) else 1.8
            val opacity = if (isFocused) (if (isDashed) 0.82 else 0.92) else 0.32
            val points = coords.map { Point.fromLngLat(it.longitude, it.latitude) }
            val feature = Feature.fromGeometry(LineString.fromLngLats(points))
            feature.addStringProperty("tripId", trip.id)
            feature.addStringProperty("color", colorHex)
            feature.addNumberProperty("dashed", if (isDashed) 1 else 0)
            feature.addNumberProperty("width", width)
            feature.addNumberProperty("opacity", opacity)
            features += feature
        }
    }
    return FeatureCollection.fromFeatures(features)
}

/**
 * 将 MapView 上的可见地点标注（ViewAnnotation）叠绘至 Mapbox GL 截屏位图，
 * 排除底图渲染表面与指南针/比例尺/徽标装饰视图，异常时安全回退至原始截屏。
 */
private fun compositeMapViewAnnotations(mapView: MapView, glBitmap: Bitmap): Bitmap = runCatching {
    val result = glBitmap.copy(Bitmap.Config.ARGB_8888, true) ?: return glBitmap
    if (mapView.width <= 0 || mapView.height <= 0) return result
    val canvas = AndroidCanvas(result)
    val scaleX = result.width.toFloat() / mapView.width.toFloat()
    val scaleY = result.height.toFloat() / mapView.height.toFloat()
    for (index in 0 until mapView.childCount) {
        val child = mapView.getChildAt(index) ?: continue
        if (child.visibility != View.VISIBLE || child.width <= 0 || child.height <= 0) continue
        if (child is SurfaceView || child is TextureView) continue
        val className = child.javaClass.name
        if (
            className.contains("Compass") ||
            className.contains("ScaleBar") ||
            className.contains("Logo") ||
            className.contains("Attribution")
        ) {
            continue
        }
        canvas.withScale(scaleX, scaleY) {
            translate(child.x, child.y)
            child.draw(this)
        }
    }
    result
}.getOrDefault(glBitmap)
