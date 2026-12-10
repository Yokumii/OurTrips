package cn.yokumi.ourtrips.feature.map

import cn.yokumi.ourtrips.core.geo.GeoMath
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.PlaybackCameraCommand
import cn.yokumi.ourtrips.core.model.PlaybackMapOverlay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Mapbox 相机目标参数（与视图单位解耦，便于单元测试）。 */
internal data class MapboxCameraSpec(
    val center: LatLng,
    val zoom: Double,
    val bearing: Double = 0.0,
    val pitch: Double = 0.0,
)

/**
 * Mapbox 墨卡托相机适配算法，精确对齐 iOS `MapboxTravelMapView.fittedViewport`：
 * 按 512dp 瓦片公式同时适配经度与纬度跨度，并根据上下悬浮控件留白自动微调视觉中心。
 */
internal object MapboxCameraMath {
    val DEFAULT_CENTER = LatLng(latitude = 35.0, longitude = 105.0)
    const val DEFAULT_ZOOM = 3.4
    const val PLACE_FOCUS_ZOOM = 11.5
    const val USER_LOCATION_ZOOM = 12.5
    const val INITIAL_FIT_MAX_ZOOM = 11.0
    const val ROUTE_FIT_MAX_ZOOM = 12.0

    private const val DEFAULT_VIEWPORT_WIDTH_DP = 390.0
    private const val DEFAULT_VIEWPORT_HEIGHT_DP = 844.0
    private const val MIN_AVAILABLE_WIDTH_DP = 160.0
    private const val MIN_AVAILABLE_HEIGHT_DP = 180.0
    private const val TILE_SIZE_DP = 512.0
    private const val ZOOM_MARGIN_OFFSET = 0.35
    private const val MIN_ZOOM = 1.5
    private const val SHEET_SHIFT_MULTIPLIER = 1.4

    fun defaultCamera(pitchForZoom: (Double) -> Double): MapboxCameraSpec = MapboxCameraSpec(
        center = DEFAULT_CENTER,
        zoom = DEFAULT_ZOOM,
        pitch = pitchForZoom(DEFAULT_ZOOM),
    )

    fun fittedCamera(
        coords: List<LatLng>,
        widthDp: Double,
        heightDp: Double,
        topInsetDp: Double = 96.0,
        bottomInsetDp: Double = 120.0,
        sideInsetDp: Double = 44.0,
        maxZoom: Double = INITIAL_FIT_MAX_ZOOM,
        pitchForZoom: (Double) -> Double = { 0.0 },
    ): MapboxCameraSpec {
        val first = coords.firstOrNull() ?: return defaultCamera(pitchForZoom)
        if (coords.size == 1) {
            val zoom = min(maxZoom, INITIAL_FIT_MAX_ZOOM)
            return MapboxCameraSpec(center = first, zoom = zoom, pitch = pitchForZoom(zoom))
        }

        val fitted = computeBoundsZoom(
            coords = coords,
            widthDp = widthDp,
            heightDp = heightDp,
            topInsetDp = topInsetDp,
            bottomInsetDp = bottomInsetDp,
            sideInsetDp = sideInsetDp,
            minAvailableHeightDp = MIN_AVAILABLE_HEIGHT_DP,
            maxZoom = maxZoom,
        )
        val computedZoom = fitted.zoom

        val midY = (GeoMath.mercatorYNormalized(fitted.minLat) + GeoMath.mercatorYNormalized(fitted.maxLat)) / 2.0
        val sheetShiftFraction = (bottomInsetDp - topInsetDp) / (2.0 * TILE_SIZE_DP * 2.0.pow(computedZoom))
        val shiftedY = (midY - sheetShiftFraction * SHEET_SHIFT_MULTIPLIER).coerceIn(-1.0, 1.0)
        val centerLat = GeoMath.inverseMercatorYNormalized(shiftedY)
        val centerLng = (fitted.minLng + fitted.maxLng) / 2.0

        return MapboxCameraSpec(
            center = LatLng(latitude = centerLat, longitude = centerLng),
            zoom = computedZoom,
            pitch = pitchForZoom(computedZoom),
        )
    }

    /**
     * 逐站回放专用相机编排（对齐 Web `camera.ts` 与 iOS `MapboxTravelMapView.applyPlaybackCamera`）：
     * - `Overview`：全行程自适应构图并按底部卡片让位；
     * - `Follow`：以当前前进点为中心对本段路径做中心对称镜像，保证起终点同框，
     *   在 3D 飞越模式下自动施加 54° 俯仰角、段航向角与缩放微增，并沿屏幕下方矢量反向偏移中心点。
     */
    fun playbackCamera(
        overlay: PlaybackMapOverlay,
        widthDp: Double,
        heightDp: Double,
        pitchForZoom: (Double) -> Double = { 0.0 },
    ): MapboxCameraSpec {
        val bottomInsetDp = overlay.bottomInsetHintDp.toDouble()
        return when (val command = overlay.cameraEvent.command) {
            is PlaybackCameraCommand.Overview -> fittedCamera(
                coords = command.points,
                widthDp = widthDp,
                heightDp = heightDp,
                bottomInsetDp = bottomInsetDp,
                maxZoom = INITIAL_FIT_MAX_ZOOM,
                pitchForZoom = pitchForZoom,
            )

            is PlaybackCameraCommand.Follow -> {
                val tipCoord = command.tip
                val stretchCoords = command.stretch
                val isSpread = GeoMath.isSpreadFromTip(tipCoord, stretchCoords)

                val baseZoom = if (isSpread) {
                    val mirrored = GeoMath.mirrorCoordinatesAroundTip(tipCoord, stretchCoords)
                    val rawZoom = computeBoundsZoom(
                        coords = mirrored,
                        widthDp = widthDp,
                        heightDp = heightDp,
                        topInsetDp = PLAYBACK_TOP_INSET_DP,
                        bottomInsetDp = bottomInsetDp,
                        sideInsetDp = PLAYBACK_SIDE_INSET_DP,
                        minAvailableHeightDp = MIN_PLAYBACK_AVAILABLE_HEIGHT_DP,
                        maxZoom = PLAYBACK_FOLLOW_MAX_ZOOM,
                    ).zoom
                    if (command.flyover) {
                        max(rawZoom, min(rawZoom + 0.5, PLAYBACK_FLYOVER_BOOST_CAP_ZOOM))
                    } else {
                        rawZoom
                    }
                } else {
                    if (command.flyover) PLAYBACK_FLYOVER_SINGLE_ZOOM else PLAYBACK_FOLLOW_SINGLE_ZOOM
                }

                val pitch = if (command.flyover) PLAYBACK_FLYOVER_PITCH else pitchForZoom(baseZoom)
                val bearing = if (command.flyover) command.headingDegrees else 0.0

                val tipY = GeoMath.mercatorYNormalized(tipCoord.latitude)
                val baseShift = (bottomInsetDp - PLAYBACK_TOP_INSET_DP) / (2.0 * TILE_SIZE_DP * 2.0.pow(baseZoom))
                val shift = baseShift * if (command.flyover) 0.85 else 1.15
                val bearingRad = bearing * PI / 180.0
                val shiftedY = (tipY - cos(bearingRad) * shift).coerceIn(-1.0, 1.0)
                val shiftedLng = (tipCoord.longitude - sin(bearingRad) * shift * 180.0).coerceIn(-180.0, 180.0)
                val centerLat = GeoMath.inverseMercatorYNormalized(shiftedY)

                MapboxCameraSpec(
                    center = LatLng(latitude = centerLat, longitude = shiftedLng),
                    zoom = baseZoom,
                    bearing = bearing,
                    pitch = pitch,
                )
            }
        }
    }

    private data class FittedBoundsZoom(
        val minLat: Double,
        val maxLat: Double,
        val minLng: Double,
        val maxLng: Double,
        val zoom: Double,
    )

    private fun computeBoundsZoom(
        coords: List<LatLng>,
        widthDp: Double,
        heightDp: Double,
        topInsetDp: Double,
        bottomInsetDp: Double,
        sideInsetDp: Double,
        minAvailableHeightDp: Double,
        maxZoom: Double,
    ): FittedBoundsZoom {
        var minLat = coords[0].latitude
        var maxLat = coords[0].latitude
        var minLng = coords[0].longitude
        var maxLng = coords[0].longitude
        for ((latitude, longitude) in coords) {
            if (latitude < minLat) minLat = latitude
            if (latitude > maxLat) maxLat = latitude
            if (longitude < minLng) minLng = longitude
            if (longitude > maxLng) maxLng = longitude
        }
        val effectiveW = if (widthDp > 0.0) widthDp else DEFAULT_VIEWPORT_WIDTH_DP
        val effectiveH = if (heightDp > 0.0) heightDp else DEFAULT_VIEWPORT_HEIGHT_DP
        val availW = max(MIN_AVAILABLE_WIDTH_DP, effectiveW - sideInsetDp * 2.0)
        val availH = max(minAvailableHeightDp, effectiveH - (topInsetDp + bottomInsetDp))

        val latFrac = max(
            abs(GeoMath.mercatorYNormalized(maxLat) - GeoMath.mercatorYNormalized(minLat)) / 2.0,
            1e-6,
        )
        val lngSpan = max(maxLng - minLng, 1e-6)
        val lngFrac = min(1.0, lngSpan / 360.0)
        val zoomX = log2(availW / (TILE_SIZE_DP * lngFrac))
        val zoomY = log2(availH / (TILE_SIZE_DP * latFrac))
        val zoom = min(maxZoom, min(zoomX, zoomY) - ZOOM_MARGIN_OFFSET).coerceAtLeast(MIN_ZOOM)
        return FittedBoundsZoom(
            minLat = minLat,
            maxLat = maxLat,
            minLng = minLng,
            maxLng = maxLng,
            zoom = zoom,
        )
    }

    private const val PLAYBACK_TOP_INSET_DP = 100.0
    private const val PLAYBACK_SIDE_INSET_DP = 44.0
    private const val MIN_PLAYBACK_AVAILABLE_HEIGHT_DP = 160.0
    private const val PLAYBACK_FOLLOW_MAX_ZOOM = 13.0
    private const val PLAYBACK_FLYOVER_BOOST_CAP_ZOOM = 12.0
    private const val PLAYBACK_FLYOVER_SINGLE_ZOOM = 11.5
    private const val PLAYBACK_FOLLOW_SINGLE_ZOOM = 10.5
    private const val PLAYBACK_FLYOVER_PITCH = 54.0
}
