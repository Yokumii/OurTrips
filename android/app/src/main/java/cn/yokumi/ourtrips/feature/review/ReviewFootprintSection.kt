package cn.yokumi.ourtrips.feature.review

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.YearPaletteDefaultColor
import cn.yokumi.ourtrips.core.geo.CityBoundary
import cn.yokumi.ourtrips.core.geo.FogOfWar
import cn.yokumi.ourtrips.core.geo.GeoMath
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.feature.map.tripColor
import kotlin.math.max
import kotlin.math.roundToInt

private const val TOP_CITIES_LIMIT = 6
private val CANVAS_PADDING_DP = 14.dp
private val TAP_FALLBACK_RADIUS_DP = 18.dp

/**
 * 足迹版图分区（对齐 iOS `footprintMapSection`）：
 * 自绘矢量城市多边形 + 航线弧与陆路轨迹 + 去重地点圆点，支持「全国 / 聚焦」一键切换、
 * 画布点击命中城市与下方 Top 6 城市榜双向联动高亮。
 */
@Composable
internal fun ReviewFootprintSection(
    state: ReviewUiState,
    cities: List<CityBoundary>,
    highlightedCityId: String?,
    fitToVisited: Boolean,
    onToggleFitMode: () -> Unit,
    onSelectCity: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val fog = state.fogResult
    val leads = if (fog.citiesCount > 0) {
        listOf(
            fog.provincesCount.toString() to stringResource(R.string.review_unit_provinces),
            fog.citiesCount.toString() to stringResource(R.string.review_unit_cities),
        )
    } else {
        emptyList()
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = modifier.fillMaxWidth()) {
        EditorialSectionHeader(
            title = stringResource(R.string.review_section_footprint),
            leads = leads,
        )

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    ReviewFootprintCanvas(
                        cities = cities,
                        weights = fog.weights,
                        trips = state.filteredTrips,
                        placeCoordinates = state.visitedCoordinates,
                        availableYears = state.availableYears,
                        highlightedCityId = highlightedCityId,
                        fitToVisited = fitToVisited,
                        onSelectCity = onSelectCity,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(236.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .testTag("review.footprintCanvas"),
                    )

                    if (fog.citiesCount > 0) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                                .clip(CircleShape)
                                .testTag("review.footprintToggle")
                                .clickable(role = Role.Button, onClick = onToggleFitMode),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            ) {
                                Icon(
                                    imageVector = if (fitToVisited) {
                                        Icons.Outlined.Public
                                    } else {
                                        Icons.Outlined.CenterFocusStrong
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = stringResource(
                                        if (fitToVisited) {
                                            R.string.review_footprint_nationwide
                                        } else {
                                            R.string.review_footprint_focus
                                        },
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                if (fog.topCities.isNotEmpty()) {
                    val topSix = fog.topCities.take(TOP_CITIES_LIMIT)
                    val maxCount = max(1, topSix.first().count)
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                        for (city in topSix) {
                            val isHighlighted = highlightedCityId == city.id
                            val isDimmed = highlightedCityId != null && !isHighlighted
                            val ratio = city.count.toFloat() / maxCount.toFloat()
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (isDimmed) 0.35f else 1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .testTag("review.topCity.${city.id}")
                                    .clickable(role = Role.Button) {
                                        onSelectCity(if (isHighlighted) null else city.id)
                                    }
                                    .padding(vertical = 2.dp),
                            ) {
                                Text(
                                    text = city.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isHighlighted) {
                                        YearPaletteDefaultColor
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(68.dp),
                                )

                                BoxWithConstraints(
                                    contentAlignment = Alignment.CenterStart,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(16.dp),
                                ) {
                                    val barWidth = (maxWidth * ratio).coerceAtLeast(10.dp)
                                    val barColor = if (isHighlighted) {
                                        YearPaletteDefaultColor
                                    } else {
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f + 0.55f * ratio)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .width(barWidth)
                                            .height(9.dp)
                                            .background(barColor, CircleShape),
                                    )
                                }

                                Text(
                                    text = stringResource(R.string.review_footprint_city_count, city.count),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReviewFootprintCanvas(
    cities: List<CityBoundary>,
    weights: Map<String, Int>,
    trips: List<TripDTO>,
    placeCoordinates: List<LatLng>,
    availableYears: List<Int>,
    highlightedCityId: String?,
    fitToVisited: Boolean,
    onSelectCity: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val canvasBg = MaterialTheme.colorScheme.surfaceVariant
    val canvasInk = MaterialTheme.colorScheme.onSurface
    val canvasBorder = MaterialTheme.colorScheme.outline
    val canvasAccent = YearPaletteDefaultColor
    val density = LocalDensity.current
    val paddingPx = with(density) { CANVAS_PADDING_DP.toPx() }
    val tapRadiusPx = with(density) { TAP_FALLBACK_RADIUS_DP.toPx() }

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val tripRouteColors = remember(trips, availableYears) {
        trips.associate { it.id to tripColor(it, availableYears) }
    }

    Canvas(
        modifier = modifier
            .onSizeChanged { canvasSize = it }
            .pointerInput(cities, weights, trips, placeCoordinates, fitToVisited, highlightedCityId, canvasSize) {
                detectTapGestures { offset ->
                    if (canvasSize.width <= 1 || canvasSize.height <= 1) return@detectTapGestures
                    val projection = FootprintProjection.create(
                        widthPx = canvasSize.width.toFloat(),
                        heightPx = canvasSize.height.toFloat(),
                        paddingPx = paddingPx,
                        cities = cities,
                        weights = weights,
                        trips = trips,
                        placeCoordinates = placeCoordinates,
                        fitToVisited = fitToVisited,
                    )
                    val tapped = projection.hitTestLitCity(
                        x = offset.x,
                        y = offset.y,
                        cities = cities,
                        weights = weights,
                        touchRadiusPx = tapRadiusPx,
                    )
                    if (tapped != null) {
                        onSelectCity(if (tapped == highlightedCityId) null else tapped)
                    } else if (highlightedCityId != null) {
                        onSelectCity(null)
                    }
                }
            },
    ) {
        drawRect(color = canvasBg)
        if (size.width <= 1f || size.height <= 1f) return@Canvas

        val projection = FootprintProjection.create(
            widthPx = size.width,
            heightPx = size.height,
            paddingPx = paddingPx,
            cities = cities,
            weights = weights,
            trips = trips,
            placeCoordinates = placeCoordinates,
            fitToVisited = fitToVisited,
        )
        val bounds = projection.visibleLonLatBounds
        val maxWeight = max(1, weights.values.maxOrNull() ?: 1)

        // 1. 周边未到访城市淡色边界轮廓
        val neighborStroke = Stroke(width = 0.55.dp.toPx())
        for (city in cities) {
            if (city.east < bounds.west || city.west > bounds.east ||
                city.north < bounds.south || city.south > bounds.north
            ) {
                continue
            }
            if (weights[city.id] != null) continue
            drawPath(path = cityPath(city, projection), color = canvasBorder, style = neighborStroke)
        }

        // 2. 已点亮城市填充（按权重平滑递增，支持点选单城高亮）
        val litStroke = Stroke(width = 0.65.dp.toPx())
        for (city in cities) {
            val weight = weights[city.id] ?: continue
            val path = cityPath(city, projection)
            val isHi = highlightedCityId == city.id
            val hasOtherHi = highlightedCityId != null && !isHi
            val baseAlpha = FogOfWar.fogIntensity(weight, maxWeight).toFloat()
            val alpha = when {
                isHi -> 0.92f
                hasOtherHi -> baseAlpha * 0.45f
                else -> baseAlpha
            }
            val fillColor = if (isHi) canvasAccent.copy(alpha = alpha) else canvasInk.copy(alpha = alpha)
            drawPath(path = path, color = fillColor)
            drawPath(path = path, color = canvasBg, style = litStroke)
        }

        // 3. 旅程轨迹（飞机/轮渡用二次贝塞尔虚线弧，陆路用旅程主题色实/虚线）
        val airDash = PathEffect.dashPathEffect(floatArrayOf(3.5.dp.toPx(), 3.dp.toPx()))
        val airStroke = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round, pathEffect = airDash)
        val landStraightDash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
        val landSolidStroke = Stroke(width = 1.75.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val landDashedStroke = Stroke(
            width = 1.75.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
            pathEffect = landStraightDash,
        )

        for (trip in trips) {
            val routeColor = (tripRouteColors[trip.id] ?: canvasAccent).copy(alpha = 0.85f)
            for (seg in trip.segments) {
                val coords = GeoMath.coordinates(seg)
                if (coords.size < 2) continue
                val isAirOrSea = seg.mode == RouteMode.PLANE || seg.mode == RouteMode.FERRY
                val path = Path()
                if (isAirOrSea) {
                    val start = projection.project(coords.first().longitude, coords.first().latitude)
                    val end = projection.project(coords.last().longitude, coords.last().latitude)
                    val dx = end.x - start.x
                    val dy = end.y - start.y
                    val controlX = (start.x + end.x) / 2f + dy * 0.18f
                    val controlY = (start.y + end.y) / 2f - dx * 0.18f
                    path.moveTo(start.x, start.y)
                    path.quadraticTo(controlX, controlY, end.x, end.y)
                    drawPath(path = path, color = canvasInk.copy(alpha = 0.35f), style = airStroke)
                } else {
                    val first = projection.project(coords.first().longitude, coords.first().latitude)
                    path.moveTo(first.x, first.y)
                    for (coord in coords.drop(1)) {
                        val pt = projection.project(coord.longitude, coord.latitude)
                        path.lineTo(pt.x, pt.y)
                    }
                    drawPath(
                        path = path,
                        color = routeColor,
                        style = if (seg.straight) landDashedStroke else landSolidStroke,
                    )
                }
            }
        }

        // 4. 去重地点圆点（3dp 网格量化去重）
        val gridPx = 3.dp.toPx().coerceAtLeast(1f)
        val dotRadius = 2.6.dp.toPx()
        val dotStroke = Stroke(width = 1.3.dp.toPx())
        val seenDots = HashSet<Long>()
        for (coord in placeCoordinates) {
            val pt = projection.project(coord.longitude, coord.latitude)
            val gx = (pt.x / gridPx).roundToInt()
            val gy = (pt.y / gridPx).roundToInt()
            val key = (gx.toLong() shl 32) xor (gy.toLong() and 0xFFFF_FFFFL)
            if (!seenDots.add(key)) continue
            val center = Offset(pt.x, pt.y)
            drawCircle(color = canvasBg, radius = dotRadius, center = center)
            drawCircle(color = canvasInk, radius = dotRadius, center = center, style = dotStroke)
        }
    }
}

private fun cityPath(city: CityBoundary, projection: FootprintProjection): Path {
    val path = Path()
    for (polygon in city.polygons) {
        for (ring in polygon) {
            if (ring.size < 3) continue
            val first = projection.project(ring[0].first, ring[0].second)
            path.moveTo(first.x, first.y)
            for (i in 1 until ring.size) {
                val pt = projection.project(ring[i].first, ring[i].second)
                path.lineTo(pt.x, pt.y)
            }
            path.close()
        }
    }
    return path
}
