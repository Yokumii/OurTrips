package cn.yokumi.ourtrips.feature.map

import cn.yokumi.ourtrips.core.geo.LatLng
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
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

    internal fun mercatorY(lat: Double): Double {
        val clamped = lat.coerceIn(-85.0, 85.0)
        val rad = clamped * PI / 180.0
        return ln(tan(PI / 4.0 + rad / 2.0)) / PI
    }

    internal fun inverseMercatorY(y: Double): Double = (2.0 * atan(exp(y * PI)) - PI / 2.0) * 180.0 / PI
}
