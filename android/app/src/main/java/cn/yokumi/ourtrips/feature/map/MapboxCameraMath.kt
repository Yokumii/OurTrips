package cn.yokumi.ourtrips.feature.map

import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.PlaybackCameraCommand
import cn.yokumi.ourtrips.core.model.PlaybackMapOverlay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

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

        var minLat = first.latitude
        var maxLat = first.latitude
        var minLng = first.longitude
        var maxLng = first.longitude
        for ((latitude, longitude) in coords) {
            if (latitude < minLat) minLat = latitude
            if (latitude > maxLat) maxLat = latitude
            if (longitude < minLng) minLng = longitude
            if (longitude > maxLng) maxLng = longitude
        }

        val effectiveW = if (widthDp > 0.0) widthDp else DEFAULT_VIEWPORT_WIDTH_DP
        val effectiveH = if (heightDp > 0.0) heightDp else DEFAULT_VIEWPORT_HEIGHT_DP
        val availW = max(MIN_AVAILABLE_WIDTH_DP, effectiveW - sideInsetDp * 2.0)
        val availH = max(MIN_AVAILABLE_HEIGHT_DP, effectiveH - (topInsetDp + bottomInsetDp))

        val latFrac = max(abs(mercatorY(maxLat) - mercatorY(minLat)) / 2.0, 1e-6)
        val lngSpan = max(maxLng - minLng, 1e-6)
        val lngFrac = min(1.0, lngSpan / 360.0)

        val zoomX = log2(availW / (TILE_SIZE_DP * lngFrac))
        val zoomY = log2(availH / (TILE_SIZE_DP * latFrac))
        val computedZoom = min(maxZoom, min(zoomX, zoomY) - ZOOM_MARGIN_OFFSET).coerceAtLeast(MIN_ZOOM)

        val midY = (mercatorY(minLat) + mercatorY(maxLat)) / 2.0
        val sheetShiftFraction = (bottomInsetDp - topInsetDp) / (2.0 * TILE_SIZE_DP * 2.0.pow(computedZoom))
        val shiftedY = (midY - sheetShiftFraction * SHEET_SHIFT_MULTIPLIER).coerceIn(-1.0, 1.0)
        val centerLat = inverseMercatorY(shiftedY)
        val centerLng = (minLng + maxLng) / 2.0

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
        return when (val command = overlay.cameraCommand) {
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
                val isSpread = stretchCoords.any {
                    abs(it.latitude - tipCoord.latitude) > 1e-5 || abs(it.longitude - tipCoord.longitude) > 1e-5
                }

                val mirrored = ArrayList<LatLng>(stretchCoords.size * 2 + 1)
                mirrored.add(tipCoord)
                for (c in stretchCoords) {
                    mirrored.add(c)
                    mirrored.add(
                        LatLng(
                            latitude = (2.0 * tipCoord.latitude - c.latitude).coerceIn(-85.0, 85.0),
                            longitude = (2.0 * tipCoord.longitude - c.longitude).coerceIn(-180.0, 180.0),
                        ),
                    )
                }

                val baseZoom = if (isSpread) {
                    val rawZoom = computeZoom(
                        coords = mirrored,
                        widthDp = widthDp,
                        heightDp = heightDp,
                        bottomInsetDp = bottomInsetDp,
                        maxZoom = PLAYBACK_FOLLOW_MAX_ZOOM,
                    )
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

                val tipY = mercatorY(tipCoord.latitude)
                val baseShift = (bottomInsetDp - PLAYBACK_TOP_INSET_DP) / (2.0 * TILE_SIZE_DP * 2.0.pow(baseZoom))
                val shift = baseShift * if (command.flyover) 0.85 else 1.15
                val bearingRad = bearing * PI / 180.0
                val shiftedY = (tipY - cos(bearingRad) * shift).coerceIn(-1.0, 1.0)
                val shiftedLng = (tipCoord.longitude - sin(bearingRad) * shift * 180.0).coerceIn(-180.0, 180.0)
                val centerLat = inverseMercatorY(shiftedY)

                MapboxCameraSpec(
                    center = LatLng(latitude = centerLat, longitude = shiftedLng),
                    zoom = baseZoom,
                    bearing = bearing,
                    pitch = pitch,
                )
            }
        }
    }

    private fun computeZoom(
        coords: List<LatLng>,
        widthDp: Double,
        heightDp: Double,
        bottomInsetDp: Double,
        maxZoom: Double,
    ): Double {
        if (coords.size < 2) return min(maxZoom, INITIAL_FIT_MAX_ZOOM)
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
        val availW = max(MIN_AVAILABLE_WIDTH_DP, effectiveW - PLAYBACK_SIDE_INSET_DP * 2.0)
        val availH = max(MIN_PLAYBACK_AVAILABLE_HEIGHT_DP, effectiveH - (PLAYBACK_TOP_INSET_DP + bottomInsetDp))

        val latFrac = max(abs(mercatorY(maxLat) - mercatorY(minLat)) / 2.0, 1e-6)
        val lngSpan = max(maxLng - minLng, 1e-6)
        val lngFrac = min(1.0, lngSpan / 360.0)
        val zoomX = log2(availW / (TILE_SIZE_DP * lngFrac))
        val zoomY = log2(availH / (TILE_SIZE_DP * latFrac))
        return min(maxZoom, min(zoomX, zoomY) - ZOOM_MARGIN_OFFSET).coerceAtLeast(MIN_ZOOM)
    }

    private const val PLAYBACK_TOP_INSET_DP = 100.0
    private const val PLAYBACK_SIDE_INSET_DP = 44.0
    private const val MIN_PLAYBACK_AVAILABLE_HEIGHT_DP = 160.0
    private const val PLAYBACK_FOLLOW_MAX_ZOOM = 13.0
    private const val PLAYBACK_FLYOVER_BOOST_CAP_ZOOM = 12.0
    private const val PLAYBACK_FLYOVER_SINGLE_ZOOM = 11.5
    private const val PLAYBACK_FOLLOW_SINGLE_ZOOM = 10.5
    private const val PLAYBACK_FLYOVER_PITCH = 54.0

    internal fun mercatorY(lat: Double): Double {
        val clamped = lat.coerceIn(-85.0, 85.0)
        val rad = clamped * PI / 180.0
        return ln(tan(PI / 4.0 + rad / 2.0)) / PI
    }

    internal fun inverseMercatorY(y: Double): Double = (2.0 * atan(exp(y * PI)) - PI / 2.0) * 180.0 / PI
}
