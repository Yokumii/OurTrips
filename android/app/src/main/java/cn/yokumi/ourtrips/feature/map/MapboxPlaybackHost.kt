package cn.yokumi.ourtrips.feature.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.PlaybackCameraTransition
import cn.yokumi.ourtrips.core.model.PlaybackMapOverlay
import cn.yokumi.ourtrips.core.model.RouteMode
import com.mapbox.geojson.Point
import com.mapbox.maps.MapView
import com.mapbox.maps.ViewAnnotationAnchor
import com.mapbox.maps.ViewAnnotationAnchorConfig
import com.mapbox.maps.extension.compose.MapboxMapComposable
import com.mapbox.maps.extension.compose.annotation.ViewAnnotation
import com.mapbox.maps.viewannotation.geometry
import com.mapbox.maps.viewannotation.viewAnnotationOptions
import kotlin.math.abs
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val PLAYBACK_SLIDE_CAMERA_DURATION_MS = 650L
private const val PLAYBACK_FOLLOW_CAMERA_DURATION_MS = 250L
private const val PLAYBACK_LABEL_OFFSET_DP = 16.0

/**
 * 统一响应回放相机事件与实测底部留白：
 * 直接收集高频流并按 revision/留白阈值去重，避免触发 `MapboxTravelMap` 整树重组；
 * 切页/模式切换强制恢复自动跟随并执行长缓动，行驶跟拍与卡片高度微调则尊重用户手动拖拽。
 */
@Composable
internal fun MapboxPlaybackCameraEffect(
    playbackOverlayFlow: StateFlow<PlaybackMapOverlay?>,
    playbackBottomInsetDpFlow: StateFlow<Float>,
    mapViewRef: MapView?,
    mapSize: IntSize,
    isCameraReleased: () -> Boolean,
    onResetCameraReleased: () -> Unit,
    pitchForZoom: (Double) -> Double,
    onApplyCamera: (MapboxCameraSpec, Long) -> Unit,
) {
    val density = LocalDensity.current
    val latestIsCameraReleased by rememberUpdatedState(isCameraReleased)
    val latestOnResetCameraReleased by rememberUpdatedState(onResetCameraReleased)
    val latestPitchForZoom by rememberUpdatedState(pitchForZoom)
    val latestOnApplyCamera by rememberUpdatedState(onApplyCamera)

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
                        latestOnResetCameraReleased()
                        PLAYBACK_SLIDE_CAMERA_DURATION_MS
                    }

                    PlaybackCameraTransition.FOLLOW_TICK -> {
                        if (latestIsCameraReleased()) return@collect
                        PLAYBACK_FOLLOW_CAMERA_DURATION_MS
                    }
                }
            } else {
                if (latestIsCameraReleased()) return@collect
                PLAYBACK_FOLLOW_CAMERA_DURATION_MS
            }
            lastAppliedRevision = event.revision
            lastAppliedInsetDp = insetDp
            val spec = MapboxCameraMath.playbackCamera(
                overlay = overlay,
                widthDp = with(density) { mapSize.width.toDp().value.toDouble() },
                heightDp = with(density) { mapSize.height.toDp().value.toDouble() },
                bottomInsetDp = insetDp.toDouble(),
                pitchForZoom = latestPitchForZoom,
            )
            latestOnApplyCamera(spec, durationMs)
        }
    }
}

/**
 * 增量同步逐站回放图层（规划虚线 / 已行进实线 / 三态站点圆点）：
 * 直接在协程中消费高频帧并通过引用追踪器短路静态图层，避免每帧重组或全量重传 GeoJSON。
 */
@Composable
internal fun MapboxPlaybackLayersEffect(
    playbackOverlayFlow: StateFlow<PlaybackMapOverlay?>,
    mapViewRef: MapView?,
    styleReadyRevision: Int,
    isMapDark: Boolean,
    isStandard3D: Boolean,
) {
    val playbackLayerTracker = remember { MapboxPlaybackLayerTracker() }
    LaunchedEffect(playbackOverlayFlow, mapViewRef, styleReadyRevision, isMapDark, isStandard3D) {
        val mapView = mapViewRef ?: return@LaunchedEffect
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
}

/** 在 Mapbox 画布内挂载逐站回放的交通方式车头徽标与当前站点名称胶囊。 */
// Mapbox Compose 11.x 在 Kotlin 2.2 K2 下的已知 @ComposableTarget 检查误报（mapbox-maps-android#2720）。
@Suppress("COMPOSE_APPLIER_CALL_MISMATCH")
@Composable
@MapboxMapComposable
internal fun MapboxPlaybackAnnotations(playbackOverlayFlow: StateFlow<PlaybackMapOverlay?>, isMapDark: Boolean) {
    MapboxPlaybackVehicleAnnotation(playbackOverlayFlow = playbackOverlayFlow)
    MapboxPlaybackLabelAnnotation(
        playbackOverlayFlow = playbackOverlayFlow,
        isMapDark = isMapDark,
    )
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
