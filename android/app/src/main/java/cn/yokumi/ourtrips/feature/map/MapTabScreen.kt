package cn.yokumi.ourtrips.feature.map

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.designsystem.EditorialModalBottomSheet
import cn.yokumi.ourtrips.core.designsystem.EditorialSecondaryButton
import cn.yokumi.ourtrips.core.designsystem.EditorialYearFilterBar
import cn.yokumi.ourtrips.core.designsystem.LocalFloatingChromeInsets
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.geo.FogOfWarResult
import cn.yokumi.ourtrips.core.geo.GeoMath
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.media.ShareImageHelper
import cn.yokumi.ourtrips.core.model.DEFAULT_PLAYBACK_BOTTOM_INSET_DP
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.PlaybackMapOverlay
import cn.yokumi.ourtrips.core.model.SpaceType
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.feature.root.PreviewSamples
import cn.yokumi.ourtrips.feature.root.SpaceTabShell
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val EmptyPlaybackOverlayFlow: StateFlow<PlaybackMapOverlay?> = MutableStateFlow(null)
internal val DefaultPlaybackBottomInsetFlow: StateFlow<Float> = MutableStateFlow(DEFAULT_PLAYBACK_BOTTOM_INSET_DP)

private val MAP_OVERLAY_PADDING = 14.dp
private val MAP_FLOATING_BUTTON_SIZE = 40.dp
private val MAP_LOGO_CLEARANCE = 24.dp

/**
 * 地图 Tab（对齐 iOS `MapTabView` 与 DESIGN.md 全出血地图规范）：
 * - 全屏画布铺满状态栏与悬浮底栏背后；
 * - 底部提供悬浮玻璃雾效统计徽章、统一胶囊年份筛选条与右侧玻璃工具按钮列；
 * - 地图设置使用暖纸编辑风底部抽屉。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MapTabScreen(
    space: ActiveSpaceState,
    indexes: SnapshotIndexes?,
    bindings: MapTabBindings,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    isActive: Boolean = true,
    allowMapbox: Boolean = true,
    onOpenTripDetail: (String) -> Unit = {},
    onOpenLightbox: (List<MediaDTO>, Int) -> Unit = { _, _ -> },
    isSeedingDemo: Boolean = false,
    onSeedDemo: (() -> Unit)? = null,
    isPickingCoordinate: Boolean = false,
    onPickCoordinate: ((LatLng) -> Unit)? = null,
    onCancelPickCoordinate: (() -> Unit)? = null,
    currentUserId: String = "",
    onAddMomentAtPlace: ((String) -> Unit)? = null,
    onDeletePlace: ((String) -> Unit)? = null,
    onEditMoment: ((MomentDTO) -> Unit)? = null,
    onDeleteMoment: ((String) -> Unit)? = null,
    playbackOverlayFlow: StateFlow<PlaybackMapOverlay?> = EmptyPlaybackOverlayFlow,
    playbackBottomInsetDpFlow: StateFlow<Float> = DefaultPlaybackBottomInsetFlow,
    onStartPlayback: ((tripId: String, startMomentId: String?) -> Unit)? = null,
) {
    val snapshot = space.snapshot
    if (snapshot == null) {
        if (isActive) {
            SpaceTabShell(
                space = space,
                icon = Icons.Filled.Layers,
                title = stringResource(R.string.tab_map),
                summary = null,
                onRetry = onRetry,
                modifier = modifier,
            )
        }
        return
    }

    val mapboxToken = snapshot.effectiveMapboxToken.trim()
    val useMapboxEngine = allowMapbox && mapboxToken.isNotEmpty()
    val systemDark = isSystemInDarkTheme()
    val isMapCanvasDark = if (useMapboxEngine) {
        bindings.settings.isMapDark(systemDark = systemDark)
    } else {
        systemDark
    }

    val shellInsets = LocalFloatingChromeInsets.current
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val topChromeInset = statusBarTop + shellInsets.calculateTopPadding()
    val bottomDockInset = navBarBottom + shellInsets.calculateBottomPadding()
    val controlsBottomInset = bottomDockInset + if (useMapboxEngine) MAP_LOGO_CLEARANCE else 0.dp

    var selectedPlaceId by remember { mutableStateOf<String?>(null) }
    var selectedTripId by remember { mutableStateOf<String?>(null) }
    var cameraRevision by remember { mutableIntStateOf(0) }
    var cameraTarget by remember { mutableStateOf<MapCameraTarget?>(null) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var telemetryEnabled by remember { mutableStateOf(true) }
    var isCapturingScreenshot by remember { mutableStateOf(false) }
    var screenshotRequestRevision by remember { mutableIntStateOf(0) }
    val vectorGraphicsLayer = rememberGraphicsLayer()
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    fun shareCapturedMap(rawBitmap: Bitmap?, isMapbox: Boolean) {
        scope.launch {
            try {
                if (rawBitmap == null) {
                    bindings.onShowMessage(resources.getString(R.string.map_screenshot_failed))
                    return@launch
                }
                val metadata = MapScreenshotMetadata.fromSnapshot(
                    snapshot = snapshot,
                    selectedYear = bindings.selectedYear,
                    availableYears = indexes?.availableYears.orEmpty(),
                    showFog = bindings.settings.showFog,
                    fogResult = bindings.fogResult,
                    isMapbox = isMapbox,
                    isDark = isMapCanvasDark,
                )
                val labels = MapScreenshotLabels.fromResources(resources)
                val cardBitmap = withContext(Dispatchers.Default) {
                    MapScreenshotRenderer.composeCard(
                        mapBitmap = rawBitmap,
                        metadata = metadata,
                        labels = labels,
                    )
                } ?: rawBitmap
                val shared = ShareImageHelper.shareBitmap(
                    context = context,
                    bitmap = cardBitmap,
                    fileNamePrefix = "map_${snapshot.space.slug}",
                    chooserTitle = resources.getString(R.string.map_screenshot_share_title),
                )
                if (!shared) {
                    bindings.onShowMessage(resources.getString(R.string.map_screenshot_failed))
                }
            } finally {
                isCapturingScreenshot = false
            }
        }
    }

    fun requestMapScreenshot() {
        if (isCapturingScreenshot) return
        isCapturingScreenshot = true
        showSettingsSheet = false
        scope.launch {
            // 等待设置抽屉退场，确保地图画布无遮挡。
            delay(360L.milliseconds)
            if (useMapboxEngine) {
                screenshotRequestRevision += 1
            } else {
                val captured = runCatching {
                    vectorGraphicsLayer.toImageBitmap().asAndroidBitmap()
                }.getOrNull()
                shareCapturedMap(rawBitmap = captured, isMapbox = false)
            }
        }
    }

    val isPlaybackActiveFlow = remember(playbackOverlayFlow) {
        playbackOverlayFlow.map { it != null }.distinctUntilChanged()
    }
    val isPlaybackActive by isPlaybackActiveFlow.collectAsStateWithLifecycle(initialValue = false)

    val (locationController, launchLocationPermission) = rememberMapLocationController()
    DisposableEffect(locationController) {
        onDispose { locationController.cancel() }
    }

    LaunchedEffect(isPlaybackActive) {
        if (isPlaybackActive) {
            selectedPlaceId = null
            selectedTripId = null
            showSettingsSheet = false
        }
    }

    LaunchedEffect(selectedPlaceId) {
        val placeId = selectedPlaceId ?: return@LaunchedEffect
        val place = snapshot.places.firstOrNull { it.id == placeId } ?: return@LaunchedEffect
        cameraTarget = MapCameraTarget.Place(LatLng(place.latitude, place.longitude))
        cameraRevision += 1
    }

    LaunchedEffect(selectedTripId) {
        val tripId = selectedTripId ?: return@LaunchedEffect
        val trip = snapshot.trips.firstOrNull { it.id == tripId } ?: return@LaunchedEffect
        val points = trip.segments.flatMap { GeoMath.coordinates(it) }
        if (points.isNotEmpty()) {
            cameraTarget = MapCameraTarget.RouteBounds(points)
            cameraRevision += 1
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (useMapboxEngine) {
            MapboxTravelMap(
                spaceKey = snapshot.space.slug,
                mapboxToken = mapboxToken,
                places = snapshot.places,
                trips = snapshot.trips,
                moments = snapshot.moments,
                selectedYear = bindings.selectedYear,
                availableYears = indexes?.availableYears.orEmpty(),
                settings = bindings.settings,
                fogWeights = bindings.fogResult?.weights.orEmpty(),
                showUserLocationPuck = isActive &&
                    locationController.hasLocatedOnce &&
                    locationController.hasLocationPermission(),
                telemetryEnabled = telemetryEnabled,
                onTelemetryStateRead = { telemetryEnabled = it },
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
                topChromeInset = topChromeInset,
                bottomChromeInset = bottomDockInset,
                isPickingCoordinate = isPickingCoordinate,
                onPickCoordinate = onPickCoordinate,
                playbackOverlayFlow = playbackOverlayFlow,
                playbackBottomInsetDpFlow = playbackBottomInsetDpFlow,
                screenshotRequestRevision = screenshotRequestRevision,
                onScreenshotCaptured = { bitmap -> shareCapturedMap(rawBitmap = bitmap, isMapbox = true) },
            )
        } else {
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
                topControlsInset = topChromeInset + 48.dp,
                bottomControlsInset = controlsBottomInset + 96.dp,
                isPickingCoordinate = isPickingCoordinate,
                onPickCoordinate = onPickCoordinate,
                playbackOverlayFlow = playbackOverlayFlow,
                playbackBottomInsetDpFlow = playbackBottomInsetDpFlow,
                modifier = Modifier.drawWithContent {
                    vectorGraphicsLayer.record { this@drawWithContent.drawContent() }
                    drawLayer(vectorGraphicsLayer)
                },
            )
        }

        // 地图悬浮控件随底图深浅自适应对比度（对齐 iOS `.environment(\.colorScheme, isMapCanvasDark)`）。
        // 切至其他 Tab 或回放激活时挂起常规覆盖层与弹窗，仅保活底层地图画布。
        if (isActive && !isPlaybackActive) {
            OurTripsTheme(darkTheme = isMapCanvasDark) {
                val colors = OurTripsThemeDefaults.colors
                Box(modifier = Modifier.fillMaxSize()) {
                    // 选点模式顶部提示横幅，或未配置 Mapbox 公开令牌时的矢量降级状态提示。
                    if (isPickingCoordinate) {
                        CoordinatePickBanner(
                            onCancel = { onCancelPickCoordinate?.invoke() },
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = topChromeInset + 8.dp, start = 16.dp, end = 16.dp),
                        )
                    } else if (!useMapboxEngine) {
                        FallbackStatusChip(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = topChromeInset + 8.dp),
                        )
                    }

                    // 空空间欢迎卡（选点模式下隐藏）。
                    if (snapshot.places.isEmpty() && !isPickingCoordinate) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            shadowElevation = 12.dp,
                            tonalElevation = 0.dp,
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
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.map_empty_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (onSeedDemo != null) {
                                    EditorialSecondaryButton(
                                        onClick = onSeedDemo,
                                        enabled = !isSeedingDemo,
                                        shape = CircleShape,
                                        height = 38.dp,
                                        modifier = Modifier.padding(top = 4.dp),
                                    ) {
                                        if (isSeedingDemo) {
                                            CircularProgressIndicator(
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.size(15.dp),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.AutoAwesome,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                        }
                                        Text(
                                            text = if (isSeedingDemo) {
                                                stringResource(R.string.space_settings_seeding_demo)
                                            } else {
                                                stringResource(R.string.map_empty_seed_demo)
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 底部控制行：选中地点/旅程弹出详情抽屉或进入选点模式时淡出让位（对齐 iOS `bottomControlsBar`）。
                    val hasDetailSelection = selectedPlaceId != null || selectedTripId != null
                    AnimatedVisibility(
                        visible = !hasDetailSelection && !isPickingCoordinate,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(
                                start = MAP_OVERLAY_PADDING,
                                end = MAP_OVERLAY_PADDING,
                                bottom = controlsBottomInset + MAP_OVERLAY_PADDING,
                            ),
                    ) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                if (bindings.settings.showFog) {
                                    bindings.fogResult?.let { FogStatsBadge(fogResult = it) }
                                }
                                val years = indexes?.availableYears.orEmpty()
                                if (years.isNotEmpty()) {
                                    EditorialYearFilterBar(
                                        years = years,
                                        selectedYear = bindings.selectedYear,
                                        allLabel = stringResource(R.string.map_year_all),
                                        showYearDots = true,
                                        allowToggleOff = true,
                                        floating = true,
                                        onSelectYear = bindings.onSetYear,
                                    )
                                }
                            }

                            // 右侧垂直地图工具列：回初始视图 / 定位 / 地图设置 / 刷新
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                FloatingMapButton(
                                    icon = Icons.Filled.Home,
                                    contentDescription = stringResource(R.string.map_reset_view),
                                    onClick = {
                                        selectedPlaceId = null
                                        selectedTripId = null
                                        cameraTarget = MapCameraTarget.FitAll
                                        cameraRevision += 1
                                    },
                                )
                                FloatingMapButton(
                                    icon = Icons.Filled.MyLocation,
                                    contentDescription = stringResource(R.string.map_locate_me),
                                    isLoading = locationController.isLocating,
                                    highlighted = locationController.hasLocatedOnce,
                                    onClick = {
                                        locationController.requestCurrentLocation(
                                            launchPermissionRequest = launchLocationPermission,
                                            onLocated = { coord ->
                                                cameraTarget = MapCameraTarget.UserLocation(coord)
                                                cameraRevision += 1
                                            },
                                            onError = bindings.onShowMessage,
                                        )
                                    },
                                )
                                FloatingMapButton(
                                    icon = Icons.Filled.Layers,
                                    contentDescription = stringResource(R.string.map_settings_open),
                                    onClick = { showSettingsSheet = true },
                                )
                                FloatingMapButton(
                                    icon = Icons.Filled.Refresh,
                                    contentDescription = stringResource(R.string.map_refresh),
                                    isLoading = space.isRefreshing,
                                    onClick = onRetry,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 地点 / 旅程详情底部抽屉（对齐 iOS `mapDetailSheet`）。
        val activePlace = selectedPlaceId?.let { id -> indexes?.placesById?.get(id) }
        val activeTrip = if (activePlace == null) {
            selectedTripId?.let { id -> indexes?.tripsById?.get(id) }
        } else {
            null
        }
        val isOrganization = snapshot.space.type == SpaceType.ORGANIZATION
        val isAdmin = snapshot.space.isAdmin
        if (isActive && !isPlaybackActive && indexes != null && !isPickingCoordinate &&
            (activePlace != null || activeTrip != null)
        ) {
            val detailSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
            EditorialModalBottomSheet(
                onDismissRequest = {
                    selectedPlaceId = null
                    selectedTripId = null
                },
                sheetState = detailSheetState,
            ) {
                if (activePlace != null) {
                    val placeDetail = remember(activePlace, snapshot) {
                        MapDetailModel.buildPlaceDetail(place = activePlace, allMoments = snapshot.moments)
                    }
                    PlaceDetailSheetContent(
                        detail = placeDetail,
                        indexes = indexes,
                        isOrganization = isOrganization,
                        onSelectTrip = { tripId ->
                            selectedPlaceId = null
                            selectedTripId = tripId
                        },
                        onOpenLightbox = onOpenLightbox,
                        onDismiss = { selectedPlaceId = null },
                        isAdmin = isAdmin,
                        currentUserId = currentUserId,
                        onAddMomentAtPlace = onAddMomentAtPlace?.let { add ->
                            { placeId ->
                                selectedPlaceId = null
                                add(placeId)
                            }
                        },
                        onDeletePlace = onDeletePlace?.let { del ->
                            { placeId ->
                                selectedPlaceId = null
                                del(placeId)
                            }
                        },
                        onEditMoment = onEditMoment,
                        onDeleteMoment = onDeleteMoment,
                    )
                } else if (activeTrip != null) {
                    val tripDetail = remember(activeTrip, indexes, snapshot) {
                        MapDetailModel.buildTripDetail(
                            trip = activeTrip,
                            placesById = indexes.placesById,
                            momentsById = indexes.momentsById,
                            allBills = snapshot.bills,
                        )
                    }
                    MapTripDetailSheetContent(
                        detail = tripDetail,
                        indexes = indexes,
                        isOrganization = isOrganization,
                        onOpenFullTrip = { tripId ->
                            selectedTripId = null
                            onOpenTripDetail(tripId)
                        },
                        onSelectPlace = { placeId ->
                            selectedTripId = null
                            selectedPlaceId = placeId
                        },
                        onOpenLightbox = onOpenLightbox,
                        onDismiss = { selectedTripId = null },
                        isAdmin = isAdmin,
                        currentUserId = currentUserId,
                        onEditMoment = onEditMoment,
                        onDeleteMoment = onDeleteMoment,
                        onStartPlayback = onStartPlayback?.let { start ->
                            { tripId, startMomentId ->
                                selectedTripId = null
                                start(tripId, startMomentId)
                            }
                        },
                    )
                }
            }
        }

        // 地图设置底部抽屉（完整对齐 iOS `MapSettingsSheet`）。
        if (isActive && !isPlaybackActive && showSettingsSheet) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
            EditorialModalBottomSheet(
                onDismissRequest = { showSettingsSheet = false },
                sheetState = sheetState,
            ) {
                MapSettingsSheetContent(
                    settings = bindings.settings,
                    useMapboxEngine = useMapboxEngine,
                    fogResult = bindings.fogResult,
                    telemetryEnabled = telemetryEnabled,
                    onTelemetryChange = { telemetryEnabled = it },
                    onUpdateSettings = bindings.onUpdateSettings,
                    onResetSettings = bindings.onResetSettings,
                    onDismiss = { showSettingsSheet = false },
                    isCapturingScreenshot = isCapturingScreenshot,
                    onRequestScreenshot = ::requestMapScreenshot,
                )
            }
        }
    }
}

@Composable
private fun CoordinatePickBanner(onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val colors = OurTripsThemeDefaults.colors
    Surface(
        shape = CircleShape,
        color = colors.glass,
        border = BorderStroke(1.dp, colors.glassBorder),
        shadowElevation = 8.dp,
        tonalElevation = 0.dp,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.MyLocation,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(R.string.map_pick_coordinate_banner),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            TextButton(onClick = onCancel) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun FallbackStatusChip(modifier: Modifier = Modifier) {
    val colors = OurTripsThemeDefaults.colors
    Surface(
        shape = CircleShape,
        color = colors.glass,
        border = BorderStroke(1.dp, colors.glassBorder),
        shadowElevation = 6.dp,
        tonalElevation = 0.dp,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Map,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = stringResource(R.string.map_fallback_mode_chip),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FloatingMapButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    isLoading: Boolean = false,
    highlighted: Boolean = false,
) {
    val colors = OurTripsThemeDefaults.colors
    Surface(
        shape = CircleShape,
        color = colors.glass,
        border = BorderStroke(1.dp, colors.glassBorder),
        shadowElevation = 8.dp,
        tonalElevation = 0.dp,
        modifier = Modifier.size(MAP_FLOATING_BUTTON_SIZE),
    ) {
        IconButton(onClick = onClick, enabled = !isLoading) {
            if (isLoading) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = if (highlighted) colors.accent else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun FogStatsBadge(fogResult: FogOfWarResult) {
    val colors = OurTripsThemeDefaults.colors
    Surface(
        shape = CircleShape,
        color = colors.glass,
        border = BorderStroke(1.dp, colors.glassBorder),
        shadowElevation = 6.dp,
        tonalElevation = 0.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Cloud,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = stringResource(
                    R.string.map_fog_stats,
                    fogResult.provincesCount,
                    fogResult.citiesCount,
                ),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 5.dp),
            )
        }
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
            allowMapbox = false,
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
            allowMapbox = false,
        )
    }
}
