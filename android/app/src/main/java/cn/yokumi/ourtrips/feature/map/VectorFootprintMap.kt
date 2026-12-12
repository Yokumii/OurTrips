package cn.yokumi.ourtrips.feature.map

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.yokumi.ourtrips.core.designsystem.YearPaletteDefaultColor
import cn.yokumi.ourtrips.core.designsystem.parseHexColor
import cn.yokumi.ourtrips.core.geo.CityBoundary
import cn.yokumi.ourtrips.core.geo.FogOfWar
import cn.yokumi.ourtrips.core.geo.GeoMath
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.PlaybackCameraTransition
import cn.yokumi.ourtrips.core.model.PlaybackMapOverlay
import cn.yokumi.ourtrips.core.model.PlaybackStopDotState
import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.ui.tripColor
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** 手势缩放边界与统一 dp 度量常数。 */
private const val DOUBLE_TAP_SCALE_JUMP = 2.2f
internal const val MAP_CANVAS_PADDING_DP = 24f
internal const val PIN_LIFT_DP = 14f
private const val PIN_HIT_RADIUS_DP = 24f
private const val ROUTE_HIT_TOLERANCE_DP = 18f
private val DEFAULT_TOP_CONTROLS_INSET = 86.dp
private val DEFAULT_BOTTOM_CONTROLS_INSET = 126.dp
private val FIT_SIDE_PADDING = 44.dp
private val CENTER_VERTICAL_SHIFT = 40.dp
private val FIT_MIN_SPAN = 18.dp
private val FIT_MIN_WIDTH = 120.dp
private val FIT_MIN_HEIGHT = 140.dp
private val CITY_CULL_MARGIN = 20.dp
private val PIN_CULL_MARGIN = 80.dp
private val PLAYBACK_TOP_PAD = 96.dp
private const val PLAYBACK_SLIDE_ANIM_MS = 500
private const val PLAYBACK_FOLLOW_ANIM_MS = 250

/**
 * 零外部依赖的矢量足迹地图（对齐 iOS VectorFootprintMapView）：
 * Compose Canvas 自绘经纬网格、城市多边形（雾效）、旅程路线与地点标记，
 * 支持拖拽平移、捏合缩放、双击缩放、点击选择与相机聚焦。
 */
@Composable
internal fun VectorFootprintMap(
    places: List<PlaceDTO>,
    trips: List<TripDTO>,
    moments: List<MomentDTO>,
    cities: List<CityBoundary>,
    selectedYear: Int?,
    availableYears: List<Int>,
    showFog: Boolean,
    showRoutes: Boolean,
    fogWeights: Map<String, Int>,
    selectedPlaceId: String?,
    selectedTripId: String?,
    cameraRequest: MapCameraRequest?,
    onSelectPlace: (String) -> Unit,
    onSelectTrip: (String) -> Unit,
    modifier: Modifier = Modifier,
    topControlsInset: Dp = DEFAULT_TOP_CONTROLS_INSET,
    bottomControlsInset: Dp = DEFAULT_BOTTOM_CONTROLS_INSET,
    isPickingCoordinate: Boolean = false,
    onPickCoordinate: ((LatLng) -> Unit)? = null,
    playbackOverlayFlow: StateFlow<PlaybackMapOverlay?> = EmptyPlaybackOverlayFlow,
    playbackBottomInsetDpFlow: StateFlow<Float> = DefaultPlaybackBottomInsetFlow,
) {
    val isPlaybackActiveFlow = remember(playbackOverlayFlow) {
        playbackOverlayFlow.map { it != null }.distinctUntilChanged()
    }
    val isPlaybackActive by isPlaybackActiveFlow.collectAsStateWithLifecycle(initialValue = false)

    val latestIsPicking by rememberUpdatedState(isPickingCoordinate)
    val latestOnPickCoordinate by rememberUpdatedState(onPickCoordinate)
    val latestHasPlayback by rememberUpdatedState(isPlaybackActive)
    var transform by remember { mutableStateOf(MapTransform()) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var lastScale by remember { mutableFloatStateOf(1f) }
    var lastOffset by remember { mutableStateOf(Offset.Zero) }
    var playbackCameraReleased by remember { mutableStateOf(false) }

    val density = LocalDensity.current
    val viewportPadding = remember(density, topControlsInset, bottomControlsInset) {
        with(density) {
            MapViewportPadding(
                canvasPx = MAP_CANVAS_PADDING_DP.dp.toPx(),
                topControlsPx = topControlsInset.toPx(),
                bottomControlsPx = bottomControlsInset.toPx(),
                sidePx = FIT_SIDE_PADDING.toPx(),
                centerVerticalShiftPx = CENTER_VERTICAL_SHIFT.toPx(),
                minFitSpanPx = FIT_MIN_SPAN.toPx(),
                minFitWidthPx = FIT_MIN_WIDTH.toPx(),
                minFitHeightPx = FIT_MIN_HEIGHT.toPx(),
            )
        }
    }
    val bounds = remember(places) { MapProjection.baseBounds(places) }

    // 相机指令：revision 递增时应用目标。
    LaunchedEffect(cameraRequest?.revision) {
        val request = cameraRequest ?: return@LaunchedEffect
        if (canvasSize.width <= 0 || latestHasPlayback) return@LaunchedEffect
        transform = applyCameraTarget(bounds, canvasSize, transform, request.target, viewportPadding)
        lastScale = transform.scale
        lastOffset = Offset(transform.offsetX, transform.offsetY)
    }

    // 统一响应回放相机事件与实测底部留白：直接消费高频流并按 revision/留白阈值去重，避免触发 VectorFootprintMap 重组；
    // collectLatest 保证新相机事件自动取消前一个过渡动画，消除并发写 transform 的竞态。
    LaunchedEffect(playbackOverlayFlow, playbackBottomInsetDpFlow, canvasSize) {
        if (canvasSize.width <= 0 || canvasSize.height <= 0) return@LaunchedEffect
        var lastAppliedRevision: Int? = null
        combine(playbackOverlayFlow, playbackBottomInsetDpFlow) { overlay, insetDp ->
            overlay to insetDp
        }
            .distinctUntilChanged { (oldOverlay, oldInset), (newOverlay, newInset) ->
                oldOverlay?.cameraEvent?.revision == newOverlay?.cameraEvent?.revision &&
                    abs(oldInset - newInset) < 2f
            }
            .collectLatest { (overlay, insetDp) ->
                if (overlay == null) {
                    lastAppliedRevision = null
                    return@collectLatest
                }
                val revisionChanged = overlay.cameraEvent.revision != lastAppliedRevision
                lastAppliedRevision = overlay.cameraEvent.revision
                val animationSpec = if (revisionChanged) {
                    when (overlay.cameraEvent.transition) {
                        PlaybackCameraTransition.SLIDE_CHANGE -> {
                            playbackCameraReleased = false
                            tween<Float>(durationMillis = PLAYBACK_SLIDE_ANIM_MS, easing = FastOutSlowInEasing)
                        }

                        PlaybackCameraTransition.FOLLOW_TICK -> {
                            if (playbackCameraReleased) return@collectLatest
                            tween<Float>(durationMillis = PLAYBACK_FOLLOW_ANIM_MS, easing = LinearEasing)
                        }
                    }
                } else {
                    if (playbackCameraReleased) return@collectLatest
                    tween<Float>(durationMillis = PLAYBACK_FOLLOW_ANIM_MS, easing = LinearEasing)
                }
                val start = transform
                val target = MapProjection.playbackTransform(
                    overlay = overlay,
                    bounds = bounds,
                    width = canvasSize.width.toFloat(),
                    height = canvasSize.height.toFloat(),
                    currentScale = start.scale,
                    topPadPx = with(density) { PLAYBACK_TOP_PAD.toPx() },
                    bottomPadPx = with(density) { insetDp.dp.toPx() },
                    viewportPadding = viewportPadding,
                )
                animate(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = animationSpec,
                ) { progress, _ ->
                    if (playbackCameraReleased) return@animate
                    transform = lerpTransform(start, target, progress)
                    lastScale = transform.scale
                    lastOffset = Offset(transform.offsetX, transform.offsetY)
                }
            }
    }

    val fogWeightsEffective = if (showFog) fogWeights else emptyMap()
    val maxWeight = (fogWeightsEffective.values.maxOrNull() ?: 1).coerceAtLeast(1)
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val unlitFill = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    val inkColor = MaterialTheme.colorScheme.onSurface
    val labelBackground = MaterialTheme.colorScheme.surface
    val textMeasurer = rememberTextMeasurer()
    val routeDashEffect = remember(density) {
        with(density) { PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())) }
    }
    val playbackPlannedDashEffect = remember(density) {
        with(density) { PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 6.dp.toPx())) }
    }

    val visibleTrips = remember(trips, selectedYear, showRoutes, selectedTripId) {
        visibleTrips(
            trips = trips,
            selectedYear = selectedYear,
            showRoutes = showRoutes,
            selectedTripId = selectedTripId,
        )
    }
    val visiblePlaces = remember(places, trips, selectedTripId, selectedYear, moments) {
        visiblePlaces(places, trips, moments, selectedTripId, selectedYear)
    }
    val activePlaceIds = remember(places, moments, trips, selectedYear) {
        activePlaceIds(places, moments, trips, selectedYear)
    }
    val cachedBasemap = remember(cities, fogWeightsEffective, maxWeight, bounds, canvasSize, viewportPadding.canvasPx) {
        if (canvasSize.width <= 0 || canvasSize.height <= 0) {
            null
        } else {
            buildCachedVectorBasemap(
                cities = cities,
                weights = fogWeightsEffective,
                maxWeight = maxWeight,
                bounds = bounds,
                width = canvasSize.width.toFloat(),
                height = canvasSize.height.toFloat(),
                canvasPaddingPx = viewportPadding.canvasPx,
            )
        }
    }

    val latestTransform by rememberUpdatedState(transform)
    val latestVisibleTrips by rememberUpdatedState(visibleTrips)
    val latestVisiblePlaces by rememberUpdatedState(visiblePlaces)
    val latestBounds by rememberUpdatedState(bounds)
    val latestCanvasSize by rememberUpdatedState(canvasSize)
    val latestViewportPadding by rememberUpdatedState(viewportPadding)
    val latestOnSelectPlace by rememberUpdatedState(onSelectPlace)
    val latestOnSelectTrip by rememberUpdatedState(onSelectTrip)

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { canvasSize = it },
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        if (latestHasPlayback) playbackCameraReleased = true
                        transform = MapTransform(
                            scale = MapProjection.clampScale(lastScale * zoom),
                            offsetX = lastOffset.x + pan.x,
                            offsetY = lastOffset.y + pan.y,
                        )
                        lastScale = transform.scale
                        lastOffset = Offset(transform.offsetX, transform.offsetY)
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { position ->
                            val currentSize = latestCanvasSize
                            if (currentSize.width <= 0) return@detectTapGestures
                            val currentBounds = latestBounds
                            val currentTransform = latestTransform
                            val currentPadding = latestViewportPadding
                            if (latestIsPicking) {
                                val picked = MapProjection.unproject(
                                    bounds = currentBounds,
                                    width = currentSize.width.toFloat(),
                                    height = currentSize.height.toFloat(),
                                    transform = currentTransform,
                                    x = position.x,
                                    y = position.y,
                                    paddingPx = currentPadding.canvasPx,
                                )
                                latestOnPickCoordinate?.invoke(picked)
                                return@detectTapGestures
                            }
                            if (latestHasPlayback) return@detectTapGestures
                            val hitPlace = hitPlace(
                                places = latestVisiblePlaces,
                                bounds = currentBounds,
                                size = currentSize,
                                transform = currentTransform,
                                density = density.density,
                                canvasPaddingPx = currentPadding.canvasPx,
                                x = position.x,
                                y = position.y,
                            )
                            if (hitPlace != null) {
                                latestOnSelectPlace(hitPlace)
                                return@detectTapGestures
                            }
                            val hitTrip = hitTripRoute(
                                trips = latestVisibleTrips,
                                bounds = currentBounds,
                                size = currentSize,
                                transform = currentTransform,
                                density = density.density,
                                canvasPaddingPx = currentPadding.canvasPx,
                                position = position,
                            )
                            if (hitTrip != null) latestOnSelectTrip(hitTrip)
                        },
                        onDoubleTap = { _ ->
                            if (latestHasPlayback) playbackCameraReleased = true
                            val currentTransform = latestTransform
                            val targetScale = if (currentTransform.scale > DOUBLE_TAP_SCALE_JUMP * 1.0f) {
                                1f
                            } else {
                                (currentTransform.scale * 2f).coerceAtMost(10f)
                            }
                            transform = if (targetScale == 1f) {
                                MapTransform()
                            } else {
                                currentTransform.copy(scale = targetScale)
                            }
                            lastScale = transform.scale
                            lastOffset = Offset(transform.offsetX, transform.offsetY)
                        },
                    )
                },
        ) {
            if (size.width <= 0 || size.height <= 0) return@Canvas
            val canvasPaddingPx = viewportPadding.canvasPx
            cachedBasemap?.let { basemap ->
                drawCachedBasemap(
                    basemap = basemap,
                    transform = transform,
                    unlitFill = unlitFill,
                    outlineColor = borderColor,
                )
            }
            if (!isPlaybackActive) {
                drawRoutes(
                    trips = visibleTrips,
                    allYears = availableYears,
                    focusedTripId = selectedTripId,
                    bounds = bounds,
                    width = size.width,
                    height = size.height,
                    transform = transform,
                    canvasPaddingPx = canvasPaddingPx,
                    dashEffect = routeDashEffect,
                )
                drawPlacePins(
                    places = visiblePlaces,
                    moments = moments,
                    trips = trips,
                    allYears = availableYears,
                    selectedYear = selectedYear,
                    activePlaceIds = activePlaceIds,
                    selectedPlaceId = selectedPlaceId,
                    bounds = bounds,
                    width = size.width,
                    height = size.height,
                    transform = transform,
                    canvasPaddingPx = canvasPaddingPx,
                    inkColor = inkColor,
                    labelBackground = labelBackground,
                    textMeasurer = textMeasurer,
                )
            }
        }

        // 独立回放前景层：隔离 30fps 高频绘制（规划/已行进折线、站点圆点与移动徽标），
        // 避免每帧重新投影并重绘底层全国城市多边形。
        if (isPlaybackActive) {
            VectorPlaybackForegroundLayer(
                playbackOverlayFlow = playbackOverlayFlow,
                bounds = bounds,
                canvasSize = canvasSize,
                transform = transform,
                canvasPaddingPx = viewportPadding.canvasPx,
                surfaceColor = labelBackground,
                plannedDashEffect = playbackPlannedDashEffect,
            )
        }
    }
}

@Composable
private fun VectorPlaybackForegroundLayer(
    playbackOverlayFlow: StateFlow<PlaybackMapOverlay?>,
    bounds: MapBounds,
    canvasSize: IntSize,
    transform: MapTransform,
    canvasPaddingPx: Float,
    surfaceColor: Color,
    plannedDashEffect: PathEffect,
) {
    val playbackOverlay by playbackOverlayFlow.collectAsStateWithLifecycle()
    val overlay = playbackOverlay ?: return
    val density = LocalDensity.current

    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (size.width <= 0 || size.height <= 0) return@Canvas
            drawPlaybackOverlay(
                overlay = overlay,
                bounds = bounds,
                width = size.width,
                height = size.height,
                transform = transform,
                canvasPaddingPx = canvasPaddingPx,
                surfaceColor = surfaceColor,
                plannedDashEffect = plannedDashEffect,
            )
        }

        // 回放移动交通徽标与当前站悬浮地名胶囊（与 Mapbox 保持一致视觉）。
        if (canvasSize.width > 0 && canvasSize.height > 0) {
            val w = canvasSize.width.toFloat()
            val h = canvasSize.height.toFloat()
            val badgeHalfPx = with(density) { 14.dp.toPx() }

            overlay.activeStopLabel?.let { label ->
                val pt = MapProjection.project(
                    bounds = bounds,
                    width = w,
                    height = h,
                    transform = transform,
                    lng = label.coordinate.longitude,
                    lat = label.coordinate.latitude,
                    paddingPx = canvasPaddingPx,
                )
                if (pt.x > -120f && pt.x < w + 120f && pt.y > -60f && pt.y < h + 60f) {
                    val labelGapPx = with(density) { 16.dp.toPx() }
                    PlaybackPlaceLabelPill(
                        text = label.text,
                        modifier = Modifier.layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            layout(placeable.width, placeable.height) {
                                placeable.placeRelative(
                                    x = (pt.x - placeable.width / 2f).roundToInt(),
                                    y = (pt.y - placeable.height - labelGapPx).roundToInt(),
                                )
                            }
                        },
                    )
                }
            }

            overlay.activeTip?.let { tip ->
                val pt = MapProjection.project(
                    bounds = bounds,
                    width = w,
                    height = h,
                    transform = transform,
                    lng = tip.longitude,
                    lat = tip.latitude,
                    paddingPx = canvasPaddingPx,
                )
                if (pt.x > -60f && pt.x < w + 60f && pt.y > -60f && pt.y < h + 60f) {
                    PlaybackVehicleHeadBadge(
                        mode = overlay.activeMode,
                        colorHex = overlay.tripColorHex,
                        modifier = Modifier.offset {
                            IntOffset(
                                x = (pt.x - badgeHalfPx).roundToInt(),
                                y = (pt.y - badgeHalfPx).roundToInt(),
                            )
                        },
                    )
                }
            }
        }
    }
}

private fun lerpTransform(start: MapTransform, target: MapTransform, fraction: Float): MapTransform = MapTransform(
    scale = start.scale + (target.scale - start.scale) * fraction,
    offsetX = start.offsetX + (target.offsetX - start.offsetX) * fraction,
    offsetY = start.offsetY + (target.offsetY - start.offsetY) * fraction,
)

// ---- 可见性过滤 ----

private fun visibleTrips(
    trips: List<TripDTO>,
    selectedYear: Int?,
    showRoutes: Boolean,
    selectedTripId: String?,
): List<TripDTO> = when {
    selectedTripId != null && !showRoutes -> trips.filter { it.id == selectedTripId }

    showRoutes -> if (selectedYear == null) {
        trips
    } else {
        trips.filter { it.coversYear(selectedYear) }
    }

    selectedTripId != null -> trips.filter { it.id == selectedTripId }

    else -> emptyList()
}

private fun visiblePlaces(
    places: List<PlaceDTO>,
    trips: List<TripDTO>,
    moments: List<MomentDTO>,
    selectedTripId: String?,
    selectedYear: Int?,
): List<PlaceDTO> {
    val filtered = selectedTripId?.let { tripId ->
        val trip = trips.firstOrNull { it.id == tripId }
        if (trip != null && trip.placeIds.isNotEmpty()) {
            places.filter { it.id in trip.placeIds }
        } else {
            places
        }
    } ?: places

    if (selectedYear == null) return filtered
    val activeIds = activePlaceIds(places, moments, trips, selectedYear)
    return filtered.filter { it.id in activeIds }
}

private fun activePlaceIds(
    places: List<PlaceDTO>,
    moments: List<MomentDTO>,
    trips: List<TripDTO>,
    selectedYear: Int?,
): Set<String> {
    if (selectedYear == null) return places.map { it.id }.toSet()
    val ids = mutableSetOf<String>()
    for (moment in moments) {
        if (moment.year == selectedYear) {
            moment.placeId?.let(ids::add)
        }
    }
    for (trip in trips) {
        if (trip.coversYear(selectedYear)) ids.addAll(trip.placeIds)
    }
    return ids
}

// ---- 命中测试 ----

private fun hitPlace(
    places: List<PlaceDTO>,
    bounds: MapBounds,
    size: IntSize,
    transform: MapTransform,
    density: Float,
    canvasPaddingPx: Float,
    x: Float,
    y: Float,
): String? {
    val hitRadius = PIN_HIT_RADIUS_DP * density
    val pinLift = PIN_LIFT_DP * density
    var bestId: String? = null
    var bestDist = hitRadius
    for (place in places) {
        val point = MapProjection.project(
            bounds = bounds,
            width = size.width.toFloat(),
            height = size.height.toFloat(),
            transform = transform,
            lng = place.longitude,
            lat = place.latitude,
            paddingPx = canvasPaddingPx,
        )
        // 与绘制一致：命中对象是视觉圆心（锚点向上提升 pinLift）。
        val dist = hypot(point.x - x, (point.y - pinLift) - y)
        if (dist < bestDist) {
            bestDist = dist
            bestId = place.id
        }
    }
    return bestId
}

private fun hitTripRoute(
    trips: List<TripDTO>,
    bounds: MapBounds,
    size: IntSize,
    transform: MapTransform,
    density: Float,
    canvasPaddingPx: Float,
    position: Offset,
): String? {
    var bestTripId: String? = null
    var bestDist = ROUTE_HIT_TOLERANCE_DP * density
    for (trip in trips) {
        for (segment in trip.segments) {
            val coords = GeoMath.coordinates(segment)
            if (coords.size < 2) continue
            var prev = MapProjection.project(
                bounds = bounds,
                width = size.width.toFloat(),
                height = size.height.toFloat(),
                transform = transform,
                lng = coords.first().longitude,
                lat = coords.first().latitude,
                paddingPx = canvasPaddingPx,
            )
            for (coord in coords.drop(1)) {
                val next = MapProjection.project(
                    bounds = bounds,
                    width = size.width.toFloat(),
                    height = size.height.toFloat(),
                    transform = transform,
                    lng = coord.longitude,
                    lat = coord.latitude,
                    paddingPx = canvasPaddingPx,
                )
                val dist = GeoMath.pointToSegmentDistance(position.x, position.y, prev.x, prev.y, next.x, next.y)
                if (dist < bestDist) {
                    bestDist = dist
                    bestTripId = trip.id
                }
                prev = next
            }
        }
    }
    return bestTripId
}

private fun applyCameraTarget(
    bounds: MapBounds,
    size: IntSize,
    current: MapTransform,
    target: MapCameraTarget,
    viewportPadding: MapViewportPadding,
): MapTransform = when (target) {
    is MapCameraTarget.Place -> MapProjection.centerOn(
        bounds = bounds,
        width = size.width.toFloat(),
        height = size.height.toFloat(),
        target = target.target,
        targetScale = max(current.scale, 3.2f),
        viewportPadding = viewportPadding,
    )

    is MapCameraTarget.RouteBounds -> MapProjection.fitBounds(
        bounds = bounds,
        width = size.width.toFloat(),
        height = size.height.toFloat(),
        points = target.points,
        currentScale = current.scale,
        viewportPadding = viewportPadding,
    )

    is MapCameraTarget.UserLocation -> MapProjection.centerOn(
        bounds = bounds,
        width = size.width.toFloat(),
        height = size.height.toFloat(),
        target = target.target,
        targetScale = max(current.scale, 3.6f),
        viewportPadding = viewportPadding,
    )

    MapCameraTarget.FitAll -> MapTransform()
}

// ---- 绘制 ----

private data class CachedCityPath(
    val path: Path,
    val baseLeft: Float,
    val baseTop: Float,
    val baseRight: Float,
    val baseBottom: Float,
    val litAlpha: Float?,
)

private data class CachedVectorBasemap(val graticulePath: Path, val cities: List<CachedCityPath>)

/**
 * 预投影经纬网格与 370 城多边形路径至基准屏幕坐标系，并预计算各城基准包围盒：
 * 绘制期先做 O(1) 视口包围盒裁剪（放大时跳过 90%+ 屏外城市，避免 Skia 重复三角剖分），
 * 再通过 `withTransform` 做纯矩阵变换，零地理投影计算、零每帧 `Path` 分配。
 */
private fun buildCachedVectorBasemap(
    cities: List<CityBoundary>,
    weights: Map<String, Int>,
    maxWeight: Int,
    bounds: MapBounds,
    width: Float,
    height: Float,
    canvasPaddingPx: Float,
): CachedVectorBasemap {
    val graticulePath = Path()
    for (lng in 70..140 step 10) {
        val p1 = MapProjection.baseProject(bounds, width, height, lng.toDouble(), 15.0, canvasPaddingPx)
        val p2 = MapProjection.baseProject(bounds, width, height, lng.toDouble(), 55.0, canvasPaddingPx)
        graticulePath.moveTo(p1.x, p1.y)
        graticulePath.lineTo(p2.x, p2.y)
    }
    for (lat in 15..55 step 10) {
        val p1 = MapProjection.baseProject(bounds, width, height, 70.0, lat.toDouble(), canvasPaddingPx)
        val p2 = MapProjection.baseProject(bounds, width, height, 140.0, lat.toDouble(), canvasPaddingPx)
        graticulePath.moveTo(p1.x, p1.y)
        graticulePath.lineTo(p2.x, p2.y)
    }

    val cachedCities = ArrayList<CachedCityPath>(cities.size)
    for (city in cities) {
        val topLeft = MapProjection.baseProject(bounds, width, height, city.west, city.north, canvasPaddingPx)
        val bottomRight = MapProjection.baseProject(bounds, width, height, city.east, city.south, canvasPaddingPx)
        val cityPath = Path()
        for (polygon in city.polygons) {
            for (ring in polygon) {
                if (ring.size < 3) continue
                val first = MapProjection.baseProject(
                    bounds = bounds,
                    width = width,
                    height = height,
                    lng = ring[0].first,
                    lat = ring[0].second,
                    paddingPx = canvasPaddingPx,
                )
                cityPath.moveTo(first.x, first.y)
                for (i in 1 until ring.size) {
                    val point = MapProjection.baseProject(
                        bounds = bounds,
                        width = width,
                        height = height,
                        lng = ring[i].first,
                        lat = ring[i].second,
                        paddingPx = canvasPaddingPx,
                    )
                    cityPath.lineTo(point.x, point.y)
                }
                cityPath.close()
            }
        }
        val weight = weights[city.id] ?: 0
        val litAlpha = if (weight > 0) FogOfWar.fogIntensity(weight, maxWeight).toFloat() else null
        cachedCities.add(
            CachedCityPath(
                path = cityPath,
                baseLeft = topLeft.x,
                baseTop = topLeft.y,
                baseRight = bottomRight.x,
                baseBottom = bottomRight.y,
                litAlpha = litAlpha,
            ),
        )
    }

    return CachedVectorBasemap(
        graticulePath = graticulePath,
        cities = cachedCities,
    )
}

private fun DrawScope.drawCachedBasemap(
    basemap: CachedVectorBasemap,
    transform: MapTransform,
    unlitFill: Color,
    outlineColor: Color,
) {
    val width = size.width
    val height = size.height
    val cx = width / 2f
    val cy = height / 2f
    val scale = transform.scale
    val offsetX = transform.offsetX
    val offsetY = transform.offsetY
    val invScale = 1f / scale.coerceAtLeast(0.01f)
    val cullMargin = CITY_CULL_MARGIN.toPx()
    val litBlue = YearPaletteDefaultColor
    val graticuleStroke = Stroke(width = 0.6.dp.toPx() * invScale)
    val unlitStroke = Stroke(width = 0.6.dp.toPx() * invScale)
    val litStroke = Stroke(width = 0.8.dp.toPx() * invScale)

    withTransform({
        translate(left = cx + offsetX, top = cy + offsetY)
        scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
        translate(left = -cx, top = -cy)
    }) {
        drawPath(basemap.graticulePath, color = outlineColor.copy(alpha = 0.45f), style = graticuleStroke)
        for (city in basemap.cities) {
            val screenLeft = (city.baseLeft - cx) * scale + cx + offsetX
            val screenRight = (city.baseRight - cx) * scale + cx + offsetX
            val screenTop = (city.baseTop - cy) * scale + cy + offsetY
            val screenBottom = (city.baseBottom - cy) * scale + cy + offsetY
            if (screenRight < -cullMargin || screenLeft > width + cullMargin ||
                screenBottom < -cullMargin || screenTop > height + cullMargin
            ) {
                continue
            }
            val alpha = city.litAlpha
            if (alpha != null) {
                drawPath(city.path, color = litBlue.copy(alpha = alpha))
                drawPath(city.path, color = litBlue.copy(alpha = 0.45f), style = litStroke)
            } else {
                drawPath(city.path, color = unlitFill)
                drawPath(city.path, color = outlineColor, style = unlitStroke)
            }
        }
    }
}

private fun DrawScope.drawRoutes(
    trips: List<TripDTO>,
    allYears: List<Int>,
    focusedTripId: String?,
    bounds: MapBounds,
    width: Float,
    height: Float,
    transform: MapTransform,
    canvasPaddingPx: Float,
    dashEffect: PathEffect,
) {
    for (trip in trips) {
        val color = tripColor(trip, allYears)
        val isFocused = focusedTripId == null || focusedTripId == trip.id
        for (segment in trip.segments) {
            val coords = GeoMath.coordinates(segment)
            if (coords.size < 2) continue
            val path = Path()
            val first = MapProjection.project(
                bounds,
                width,
                height,
                transform,
                coords.first().longitude,
                coords.first().latitude,
                canvasPaddingPx,
            )
            path.moveTo(first.x, first.y)
            for (coord in coords.drop(1)) {
                val point = MapProjection.project(
                    bounds,
                    width,
                    height,
                    transform,
                    coord.longitude,
                    coord.latitude,
                    canvasPaddingPx,
                )
                path.lineTo(point.x, point.y)
            }
            val isDashed = segment.straight || segment.mode == RouteMode.PLANE || segment.mode == RouteMode.FERRY
            val strokeWidth = if (isFocused) (if (isDashed) 2.0.dp else 2.8.dp) else 1.5.dp
            val style = Stroke(
                width = strokeWidth.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = if (isDashed) dashEffect else null,
            )
            drawPath(path, color = color.copy(alpha = if (isFocused) 0.9f else 0.3f), style = style)
        }
    }
}

private fun DrawScope.drawPlaybackOverlay(
    overlay: PlaybackMapOverlay,
    bounds: MapBounds,
    width: Float,
    height: Float,
    transform: MapTransform,
    canvasPaddingPx: Float,
    surfaceColor: Color,
    plannedDashEffect: PathEffect,
) {
    val accent = parseHexColor(overlay.tripColorHex, fallback = YearPaletteDefaultColor)

    if (overlay.plannedRoute.size >= 2) {
        val plannedPath = Path()
        val first = MapProjection.project(
            bounds = bounds,
            width = width,
            height = height,
            transform = transform,
            lng = overlay.plannedRoute[0].longitude,
            lat = overlay.plannedRoute[0].latitude,
            paddingPx = canvasPaddingPx,
        )
        plannedPath.moveTo(first.x, first.y)
        for (i in 1 until overlay.plannedRoute.size) {
            val pt = overlay.plannedRoute[i]
            val p = MapProjection.project(bounds, width, height, transform, pt.longitude, pt.latitude, canvasPaddingPx)
            plannedPath.lineTo(p.x, p.y)
        }
        drawPath(
            path = plannedPath,
            color = accent.copy(alpha = 0.32f),
            style = Stroke(
                width = 2.2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = plannedDashEffect,
            ),
        )
    }

    if (overlay.drawnRoute.size >= 2) {
        val drawnPath = Path()
        val first = MapProjection.project(
            bounds = bounds,
            width = width,
            height = height,
            transform = transform,
            lng = overlay.drawnRoute[0].longitude,
            lat = overlay.drawnRoute[0].latitude,
            paddingPx = canvasPaddingPx,
        )
        drawnPath.moveTo(first.x, first.y)
        for (i in 1 until overlay.drawnRoute.size) {
            val pt = overlay.drawnRoute[i]
            val p = MapProjection.project(bounds, width, height, transform, pt.longitude, pt.latitude, canvasPaddingPx)
            drawnPath.lineTo(p.x, p.y)
        }
        drawPath(
            path = drawnPath,
            color = accent.copy(alpha = 0.95f),
            style = Stroke(
                width = 3.4.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }

    val strokeWidthPx = 2.dp.toPx()
    val haloRadiusPx = 13.dp.toPx()
    for (dot in overlay.stopDots) {
        val pt = MapProjection.project(
            bounds = bounds,
            width = width,
            height = height,
            transform = transform,
            lng = dot.coordinate.longitude,
            lat = dot.coordinate.latitude,
            paddingPx = canvasPaddingPx,
        )
        val center = Offset(pt.x, pt.y)
        val radiusPx = when (dot.state) {
            PlaybackStopDotState.CURRENT -> 7.5.dp.toPx()
            PlaybackStopDotState.VISITED -> 5.0.dp.toPx()
            PlaybackStopDotState.UPCOMING -> 4.5.dp.toPx()
        }
        if (dot.state == PlaybackStopDotState.CURRENT) {
            drawCircle(color = accent.copy(alpha = 0.22f), radius = haloRadiusPx, center = center)
        }
        val fillColor = if (dot.state == PlaybackStopDotState.UPCOMING) surfaceColor else accent
        val strokeColor = if (dot.state == PlaybackStopDotState.UPCOMING) accent else surfaceColor
        drawCircle(color = fillColor, radius = radiusPx, center = center)
        drawCircle(color = strokeColor, radius = radiusPx, center = center, style = Stroke(width = strokeWidthPx))
    }
}

private fun DrawScope.drawPlacePins(
    places: List<PlaceDTO>,
    moments: List<MomentDTO>,
    trips: List<TripDTO>,
    allYears: List<Int>,
    selectedYear: Int?,
    activePlaceIds: Set<String>,
    selectedPlaceId: String?,
    bounds: MapBounds,
    width: Float,
    height: Float,
    transform: MapTransform,
    canvasPaddingPx: Float,
    inkColor: Color,
    labelBackground: Color,
    textMeasurer: TextMeasurer,
) {
    // pin 的视觉偏移与命中半径用同一单位（dp），保证点击位置与绘制一致。
    val pinLift = PIN_LIFT_DP.dp.toPx()
    val cullMargin = PIN_CULL_MARGIN.toPx()
    val labelOffset = 20.dp.toPx()
    val labelPadX = 4.dp.toPx()
    val labelPadY = 2.dp.toPx()
    for (place in places) {
        val point = MapProjection.project(
            bounds,
            width,
            height,
            transform,
            place.longitude,
            place.latitude,
            canvasPaddingPx,
        )
        if (point.x < -cullMargin || point.x > width + cullMargin ||
            point.y < -cullMargin || point.y > height + cullMargin
        ) {
            continue
        }
        val isDimmed = selectedYear != null && place.id !in activePlaceIds
        val isSelected = selectedPlaceId == place.id
        val accent = placeYearColor(place.id, moments, trips, allYears, selectedYear)

        // 针形标记：主题色圆 + 白描边（简化自 iOS PlacePinView，完整形态随地点功能迁移）。
        drawCircle(
            color = Color.White.copy(alpha = if (isDimmed) 0.5f else 0.95f),
            radius = (if (isSelected) 11.dp else 8.dp).toPx(),
            center = Offset(point.x, point.y - pinLift),
        )
        drawCircle(
            color = if (isDimmed) accent.copy(alpha = 0.35f) else accent,
            radius = (if (isSelected) 9.dp else 6.dp).toPx(),
            center = Offset(point.x, point.y - pinLift),
        )

        val showLabel = transform.scale >= 1.2f || isSelected || places.size <= 14
        if (showLabel && !isDimmed) {
            val labelStyle = TextStyle(
                fontSize = 10.sp,
                color = inkColor.copy(alpha = if (isSelected) 1f else 0.8f),
            )
            val measured = textMeasurer.measure(text = place.name, style = labelStyle)
            val labelCenter = Offset(point.x, point.y - pinLift - labelOffset)
            drawRect(
                color = labelBackground.copy(alpha = 0.9f),
                topLeft = Offset(
                    labelCenter.x - measured.size.width / 2f - labelPadX,
                    labelCenter.y - measured.size.height / 2f - labelPadY,
                ),
                size = Size(
                    measured.size.width + labelPadX * 2,
                    measured.size.height + labelPadY * 2,
                ),
            )
            drawText(
                measured,
                topLeft = Offset(
                    labelCenter.x - measured.size.width / 2f,
                    labelCenter.y - measured.size.height / 2f,
                ),
            )
        }
    }
}
