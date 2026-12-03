package cn.yokumi.ourtrips.feature.map

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.designsystem.colorForYear
import cn.yokumi.ourtrips.core.geo.FogOfWarResult
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.feature.root.PreviewSamples
import cn.yokumi.ourtrips.feature.root.SpaceTabShell

private val MAP_OVERLAY_PADDING = 14.dp
private val MAP_FLOATING_BUTTON_SIZE = 48.dp
private val MAP_TOP_CONTROLS_INSET = MAP_OVERLAY_PADDING + MAP_FLOATING_BUTTON_SIZE + 24.dp
private val MAP_BOTTOM_CONTROLS_INSET = MAP_OVERLAY_PADDING + 32.dp + 8.dp + 48.dp + 24.dp

/**
 * 地图 Tab：零外部依赖矢量足迹引擎（网格 / 雾效 / 路线 / 地点标记），
 * 顶部提供回到初始视图与地图设置，底部是雾效统计徽章与年份过滤。
 * 状态与动作经 [MapTabBindings] 由 Hilt 接线方组装，本组件保持纯 UI。
 * 路线回放、坐标拾取与详情抽屉随对应功能迁移。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MapTabScreen(
    space: ActiveSpaceState,
    indexes: SnapshotIndexes?,
    bindings: MapTabBindings,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snapshot = space.snapshot
    if (snapshot == null) {
        // 未就绪（加载中 / 出错）沿用通用外壳的三态布局。
        SpaceTabShell(
            space = space,
            icon = Icons.Filled.Layers,
            title = stringResource(R.string.tab_map),
            summary = null,
            onRetry = onRetry,
            modifier = modifier,
        )
        return
    }

    var selectedPlaceId by remember { mutableStateOf<String?>(null) }
    var selectedTripId by remember { mutableStateOf<String?>(null) }
    var cameraRevision by remember { mutableIntStateOf(0) }
    var cameraTarget by remember { mutableStateOf<MapCameraTarget?>(null) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    LaunchedEffect(snapshot.places, snapshot.moments, snapshot.trips, bindings.selectedYear) {
        bindings.computeFog(snapshot.places, snapshot.moments, snapshot.trips, bindings.selectedYear)
    }

    LaunchedEffect(selectedTripId) {
        val tripId = selectedTripId ?: return@LaunchedEffect
        val trip = snapshot.trips.firstOrNull { it.id == tripId } ?: return@LaunchedEffect
        val points = trip.segments.flatMap { cn.yokumi.ourtrips.core.geo.GeoMath.coordinates(it) }
        if (points.isNotEmpty()) {
            cameraTarget = MapCameraTarget.RouteBounds(points)
            cameraRevision += 1
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        VectorFootprintMap(
            places = snapshot.places,
            trips = snapshot.trips,
            moments = snapshot.moments,
            cities = bindings.cities,
            selectedYear = bindings.selectedYear,
            availableYears = indexes?.availableYears.orEmpty(),
            showFog = bindings.settings.showFog,
            showRoutes = bindings.settings.showRoutes,
            fogWeights = bindings.fogResult?.weights.orEmpty(),
            selectedPlaceId = selectedPlaceId,
            selectedTripId = selectedTripId,
            cameraRequest = cameraTarget?.let { MapCameraRequest(cameraRevision, it) },
            onSelectPlace = { placeId ->
                selectedPlaceId = if (selectedPlaceId == placeId) null else placeId
                selectedTripId = null
            },
            onSelectTrip = { tripId ->
                selectedTripId = tripId
                selectedPlaceId = null
            },
            topControlsInset = MAP_TOP_CONTROLS_INSET,
            bottomControlsInset = MAP_BOTTOM_CONTROLS_INSET,
        )

        // 顶部浮动控制：回初始视图 + 地图设置。
        Row(
            horizontalArrangement = Arrangement.End,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(MAP_OVERLAY_PADDING),
        ) {
            FloatingMapButton(
                icon = Icons.Filled.Home,
                contentDescription = stringResource(R.string.map_reset_view),
                onClick = {
                    cameraTarget = MapCameraTarget.FitAll
                    cameraRevision += 1
                },
            )
            FloatingMapButton(
                icon = Icons.Filled.Layers,
                contentDescription = stringResource(R.string.map_settings_open),
                onClick = { showSettingsSheet = true },
            )
        }

        // 空空间欢迎卡。
        if (snapshot.places.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 28.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(20.dp),
                ) {
                    Text(
                        text = stringResource(R.string.map_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(R.string.map_empty_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 底部控制：雾效徽章 + 年份过滤。
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(MAP_OVERLAY_PADDING),
        ) {
            if (bindings.settings.showFog) {
                bindings.fogResult?.let { FogStatsBadge(fogResult = it) }
            }
            val years = indexes?.availableYears.orEmpty()
            if (years.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    YearChip(
                        label = stringResource(R.string.map_year_all),
                        colorDot = null,
                        selected = bindings.selectedYear == null,
                        onClick = { bindings.onSetYear(null) },
                    )
                    for (year in years) {
                        YearChip(
                            label = year.toString(),
                            colorDot = colorForYear(year, years),
                            selected = bindings.selectedYear == year,
                            onClick = { bindings.onSetYear(if (bindings.selectedYear == year) null else year) },
                        )
                    }
                }
            }
        }

        // 地图设置 sheet（矢量引擎相关开关；Mapbox 样式项随 Mapbox 引擎迁移）。
        if (showSettingsSheet) {
            ModalBottomSheet(onDismissRequest = { showSettingsSheet = false }) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp),
                ) {
                    Text(
                        text = stringResource(R.string.map_settings_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    SettingRow(
                        title = stringResource(R.string.map_settings_show_routes),
                        checked = bindings.settings.showRoutes,
                        onCheckedChange = bindings.onSetShowRoutes,
                    )
                    SettingRow(
                        title = stringResource(R.string.map_settings_show_fog),
                        checked = bindings.settings.showFog,
                        onCheckedChange = bindings.onSetShowFog,
                    )
                    bindings.fogResult?.let { stats ->
                        FogStatsRow(fogResult = stats)
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingMapButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        modifier = Modifier.padding(start = 8.dp),
    ) {
        IconButton(onClick = onClick) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun YearChip(
    label: String,
    colorDot: Color?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                colorDot?.let {
                    Box(
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(8.dp)
                            .background(it, CircleShape),
                    )
                }
                Text(label)
            }
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        ),
    )
}

@Composable
private fun FogStatsBadge(fogResult: FogOfWarResult) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Cloud,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = stringResource(
                    R.string.map_fog_stats,
                    fogResult.provincesCount,
                    fogResult.citiesCount,
                ),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 5.dp),
            )
        }
    }
}

@Composable
private fun FogStatsRow(fogResult: FogOfWarResult) {
    val top = fogResult.topCities.take(5).joinToString("、") { "${it.name}×${it.count}" }
    Text(
        text = stringResource(R.string.map_fog_top_cities, top),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SettingRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Preview(showBackground = true)
@Composable
private fun MapTabScreenEmptyPreview() {
    OurTripsTheme {
        val snapshot = PreviewSamples.snapshot(placeCount = 0)
        MapTabScreen(
            space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
            indexes = SnapshotIndexes(snapshot),
            bindings = MapTabBindings(),
            onRetry = {},
        )
    }
}

@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MapTabScreenDarkPreview() {
    OurTripsTheme {
        val snapshot = PreviewSamples.snapshot(placeCount = 8)
        MapTabScreen(
            space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
            indexes = SnapshotIndexes(snapshot),
            bindings = MapTabBindings(settings = MapSettings(showFog = true)),
            onRetry = {},
        )
    }
}
