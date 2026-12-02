package cn.yokumi.ourtrips.feature.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.yokumi.ourtrips.core.designsystem.placeYearColor
import cn.yokumi.ourtrips.core.designsystem.tripColor
import cn.yokumi.ourtrips.core.geo.CityBoundary
import cn.yokumi.ourtrips.core.geo.GeoMath
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.core.model.TripDTO
import kotlin.math.max
import kotlin.math.sqrt

/** 手势缩放边界，与 iOS 相同。 */
private const val MIN_SCALE = 0.75f
private const val MAX_SCALE = 16f
private const val DOUBLE_TAP_SCALE_JUMP = 2.2f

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
) {
    var transform by remember { mutableStateOf(MapTransform()) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var lastScale by remember { mutableFloatStateOf(1f) }
    var lastOffset by remember { mutableStateOf(Offset.Zero) }

    val bounds = remember(places) { MapProjection.baseBounds(places) }

    // 相机指令：revision 递增时应用目标。
    LaunchedEffect(cameraRequest?.revision) {
        val request = cameraRequest ?: return@LaunchedEffect
        if (canvasSize.width <= 0) return@LaunchedEffect
        transform = applyCameraTarget(bounds, canvasSize, transform, request.target)
        lastScale = transform.scale
        lastOffset = Offset(transform.offsetX, transform.offsetY)
    }

    val fogWeightsEffective = if (showFog) fogWeights else emptyMap()
    val maxWeight = (fogWeightsEffective.values.maxOrNull() ?: 1).coerceAtLeast(1).toDouble()
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val unlitFill = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    val inkColor = MaterialTheme.colorScheme.onSurface
    val labelBackground = MaterialTheme.colorScheme.surface
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    val visibleTrips = remember(trips, selectedYear, showRoutes, selectedTripId) {
        visibleTrips(trips = trips, selectedYear = selectedYear, showRoutes = showRoutes, selectedTripId = selectedTripId)
    }
    val visiblePlaces = remember(places, trips, selectedTripId, selectedYear, moments) {
        visiblePlaces(places, trips, moments, selectedTripId, selectedYear)
    }
    val activePlaceIds = remember(places, moments, trips, selectedYear) {
        activePlaceIds(places, moments, trips, selectedYear)
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { canvasSize = it }
            .pointerInput(showRoutes, selectedYear, trips) {
                detectTransformGestures { _, pan, zoom, _ ->
                    transform = MapTransform(
                        scale = MapProjection.clampScale(lastScale * zoom),
                        offsetX = lastOffset.x + pan.x,
                        offsetY = lastOffset.y + pan.y,
                    )
                    lastScale = transform.scale
                    lastOffset = Offset(transform.offsetX, transform.offsetY)
                }
            }
            .pointerInput(visibleTrips, places, canvasSize, transform) {
                detectTapGestures(
                    onTap = { position ->
                        if (canvasSize.width <= 0) return@detectTapGestures
                        val hitPlace = hitPlace(
                            places = visiblePlaces,
                            bounds = bounds,
                            size = canvasSize,
                            transform = transform,
                            density = density.density,
                            x = position.x,
                            y = position.y,
                        )
                        if (hitPlace != null) {
                            onSelectPlace(hitPlace)
                            return@detectTapGestures
                        }
                        val hitTrip = hitTripRoute(visibleTrips, bounds, canvasSize, transform, position)
                        if (hitTrip != null) onSelectTrip(hitTrip)
                    },
                    onDoubleTap = { _ ->
                        val targetScale = if (transform.scale > DOUBLE_TAP_SCALE_JUMP * 1.0f) {
                            1f
                        } else {
                            (transform.scale * 2f).coerceAtMost(10f)
                        }
                        transform = if (targetScale == 1f) {
                            MapTransform()
                        } else {
                            transform.copy(scale = targetScale)
                        }
                        lastScale = transform.scale
                        lastOffset = Offset(transform.offsetX, transform.offsetY)
                    },
                )
            },
    ) {
        if (size.width <= 0 || size.height <= 0) return@Canvas
        drawGraticule(bounds, size.width, size.height, transform, borderColor)
        drawCities(
            cities = cities,
            weights = fogWeightsEffective,
            maxWeight = maxWeight,
            bounds = bounds,
            width = size.width,
            height = size.height,
            transform = transform,
            unlitFill = unlitFill,
            outlineColor = borderColor,
        )
        drawRoutes(
            trips = visibleTrips,
            allYears = availableYears,
            focusedTripId = selectedTripId,
            bounds = bounds,
            width = size.width,
            height = size.height,
            transform = transform,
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
            inkColor = inkColor,
            labelBackground = labelBackground,
            textMeasurer = textMeasurer,
            density = density.density,
        )
    }
}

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
        trips.filter { trip ->
            val sy = trip.startDate.take(4).toIntOrNull() ?: 0
            val ey = trip.endDate.take(4).toIntOrNull() ?: 0
            sy <= selectedYear && ey >= selectedYear
        }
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
        if (moment.dateKey.take(4).toIntOrNull() == selectedYear) {
            moment.placeId?.let(ids::add)
        }
    }
    for (trip in trips) {
        val sy = trip.startDate.take(4).toIntOrNull() ?: 0
        val ey = trip.endDate.take(4).toIntOrNull() ?: 0
        if (sy <= selectedYear && ey >= selectedYear) ids.addAll(trip.placeIds)
    }
    return ids
}

// ---- 命中测试 ----

private const val PIN_HIT_RADIUS_DP = 24f
private const val ROUTE_HIT_TOLERANCE_PX = 18f

private fun hitPlace(
    places: List<PlaceDTO>,
    bounds: MapBounds,
    size: IntSize,
    transform: MapTransform,
    density: Float,
    x: Float,
    y: Float,
): String? {
    val hitRadius = PIN_HIT_RADIUS_DP * density
    val pinLift = 14f * density
    var bestId: String? = null
    var bestDist = hitRadius
    for (place in places) {
        val point = MapProjection.project(bounds, size.width.toFloat(), size.height.toFloat(), transform, place.longitude, place.latitude)
        // 与绘制一致：命中对象是视觉圆心（锚点向上提升 pinLift）。
        val dist = kotlin.math.hypot(point.x - x, (point.y - pinLift) - y)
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
    position: Offset,
): String? {
    var bestTripId: String? = null
    var bestDist = ROUTE_HIT_TOLERANCE_PX
    for (trip in trips) {
        for (segment in trip.segments) {
            val coords = GeoMath.coordinates(segment)
            if (coords.size < 2) continue
            var prev = MapProjection.project(bounds, size.width.toFloat(), size.height.toFloat(), transform, coords.first().longitude, coords.first().latitude)
            for (coord in coords.drop(1)) {
                val next = MapProjection.project(bounds, size.width.toFloat(), size.height.toFloat(), transform, coord.longitude, coord.latitude)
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
): MapTransform = when (target) {
    is MapCameraTarget.Place -> MapProjection.centerOn(
        bounds = bounds,
        width = size.width.toFloat(),
        height = size.height.toFloat(),
        currentScale = current.scale,
        target = target.target,
        targetScale = max(current.scale, 3.2f),
    )

    is MapCameraTarget.RouteBounds -> MapProjection.fitBounds(
        bounds = bounds,
        width = size.width.toFloat(),
        height = size.height.toFloat(),
        points = target.points,
        currentScale = current.scale,
    )

    MapCameraTarget.FitAll -> MapTransform()
}

// ---- 绘制 ----

private fun DrawScope.drawGraticule(
    bounds: MapBounds,
    width: Float,
    height: Float,
    transform: MapTransform,
    color: Color,
) {
    val path = Path()
    for (lng in 70..140 step 10) {
        val p1 = MapProjection.project(bounds, width, height, transform, lng.toDouble(), 15.0)
        val p2 = MapProjection.project(bounds, width, height, transform, lng.toDouble(), 55.0)
        path.moveTo(p1.x, p1.y)
        path.lineTo(p2.x, p2.y)
    }
    for (lat in 15..55 step 10) {
        val p1 = MapProjection.project(bounds, width, height, transform, 70.0, lat.toDouble())
        val p2 = MapProjection.project(bounds, width, height, transform, 140.0, lat.toDouble())
        path.moveTo(p1.x, p1.y)
        path.lineTo(p2.x, p2.y)
    }
    drawPath(path, color = color.copy(alpha = 0.45f), style = Stroke(width = 0.6f))
}

private fun DrawScope.drawCities(
    cities: List<CityBoundary>,
    weights: Map<String, Int>,
    maxWeight: Double,
    bounds: MapBounds,
    width: Float,
    height: Float,
    transform: MapTransform,
    unlitFill: Color,
    outlineColor: Color,
) {
    val litBlue = Color(0xFF3B82F6)
    for (city in cities) {
        val topLeft = MapProjection.project(bounds, width, height, transform, city.west, city.north)
        val bottomRight = MapProjection.project(bounds, width, height, transform, city.east, city.south)
        if (bottomRight.x < -20f || topLeft.x > width + 20f ||
            bottomRight.y < -20f || topLeft.y > height + 20f
        ) {
            continue
        }

        val path = Path()
        for (polygon in city.polygons) {
            for (ring in polygon) {
                if (ring.size < 3) continue
                val first = MapProjection.project(bounds, width, height, transform, ring[0].first, ring[0].second)
                path.moveTo(first.x, first.y)
                for (i in 1 until ring.size) {
                    val point = MapProjection.project(bounds, width, height, transform, ring[i].first, ring[i].second)
                    path.lineTo(point.x, point.y)
                }
                path.close()
            }
        }

        val weight = weights[city.id] ?: 0
        if (weight > 0) {
            val intensity = 0.22 + 0.52 * sqrt(weight.toDouble() / maxWeight)
            drawPath(path, color = litBlue.copy(alpha = intensity.toFloat()))
            drawPath(path, color = litBlue.copy(alpha = 0.45f), style = Stroke(width = 0.8f))
        } else {
            drawPath(path, color = unlitFill)
            drawPath(path, color = outlineColor, style = Stroke(width = 0.6f))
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
) {
    for (trip in trips) {
        val color = tripColor(trip, allYears)
        val isFocused = focusedTripId == null || focusedTripId == trip.id
        for (segment in trip.segments) {
            val coords = GeoMath.coordinates(segment)
            if (coords.size < 2) continue
            val path = Path()
            val first = MapProjection.project(bounds, width, height, transform, coords.first().longitude, coords.first().latitude)
            path.moveTo(first.x, first.y)
            for (coord in coords.drop(1)) {
                val point = MapProjection.project(bounds, width, height, transform, coord.longitude, coord.latitude)
                path.lineTo(point.x, point.y)
            }
            val isDashed = segment.straight || segment.mode == RouteMode.PLANE || segment.mode == RouteMode.FERRY
            val style = Stroke(
                width = if (isFocused) (if (isDashed) 2.0f else 2.8f) else 1.5f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = if (isDashed) {
                    PathEffect.dashPathEffect(floatArrayOf(6f, 5f))
                } else {
                    null
                },
            )
            drawPath(path, color = color.copy(alpha = if (isFocused) 0.9f else 0.3f), style = style)
        }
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
    inkColor: Color,
    labelBackground: Color,
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
    density: Float,
) {
    // pin 的视觉偏移与命中半径用同一单位（dp），保证点击位置与绘制一致。
    val pinLift = 14f * density
    for (place in places) {
        val point = MapProjection.project(bounds, width, height, transform, place.longitude, place.latitude)
        if (point.x < -80f || point.x > width + 80f || point.y < -80f || point.y > height + 80f) {
            continue
        }
        val isDimmed = selectedYear != null && place.id !in activePlaceIds
        val isSelected = selectedPlaceId == place.id
        val accent = placeYearColor(place.id, moments, trips, allYears, selectedYear)

        // 针形标记：主题色圆 + 白描边（简化自 iOS PlacePinView，完整形态随地点功能迁移）。
        drawCircle(
            color = Color.White.copy(alpha = if (isDimmed) 0.5f else 0.95f),
            radius = if (isSelected) 11f * density else 8f * density,
            center = Offset(point.x, point.y - pinLift),
        )
        drawCircle(
            color = if (isDimmed) accent.copy(alpha = 0.35f) else accent,
            radius = if (isSelected) 9f * density else 6f * density,
            center = Offset(point.x, point.y - pinLift),
        )

        val showLabel = transform.scale >= 1.2f || isSelected || places.size <= 14
        if (showLabel && !isDimmed) {
            val labelStyle = TextStyle(
                fontSize = 10.sp,
                color = inkColor.copy(alpha = if (isSelected) 1f else 0.8f),
            )
            val measured = textMeasurer.measure(text = place.name, style = labelStyle)
            val labelCenter = Offset(point.x, point.y - pinLift - 20f * density)
            drawRect(
                color = labelBackground.copy(alpha = 0.9f),
                topLeft = Offset(labelCenter.x - measured.size.width / 2f - 4f, labelCenter.y - measured.size.height / 2f - 2f),
                size = androidx.compose.ui.geometry.Size(
                    measured.size.width + 8f,
                    measured.size.height + 4f,
                ),
            )
            drawText(measured, topLeft = Offset(labelCenter.x - measured.size.width / 2f, labelCenter.y - measured.size.height / 2f))
        }
    }
}
