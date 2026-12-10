package cn.yokumi.ourtrips.feature.map

import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.PlaybackMapOverlay
import cn.yokumi.ourtrips.core.model.PlaybackStopDot
import com.mapbox.geojson.Feature
import com.mapbox.geojson.FeatureCollection
import com.mapbox.geojson.LineString
import com.mapbox.geojson.Point
import com.mapbox.maps.Style
import com.mapbox.maps.extension.style.expressions.generated.Expression
import com.mapbox.maps.extension.style.layers.addLayer
import com.mapbox.maps.extension.style.layers.generated.CircleLayer
import com.mapbox.maps.extension.style.layers.generated.LineLayer
import com.mapbox.maps.extension.style.layers.generated.circleLayer
import com.mapbox.maps.extension.style.layers.generated.lineLayer
import com.mapbox.maps.extension.style.layers.getLayerAs
import com.mapbox.maps.extension.style.layers.properties.generated.LineCap
import com.mapbox.maps.extension.style.layers.properties.generated.LineJoin
import com.mapbox.maps.extension.style.sources.addSource
import com.mapbox.maps.extension.style.sources.generated.GeoJsonSource
import com.mapbox.maps.extension.style.sources.generated.geoJsonSource
import com.mapbox.maps.extension.style.sources.getSourceAs

private const val PLAYBACK_PLANNED_SOURCE_ID = "ourtrips-playback-planned"
private const val PLAYBACK_PLANNED_LAYER_ID = "ourtrips-playback-planned"
private const val PLAYBACK_DRAWN_SOURCE_ID = "ourtrips-playback-drawn"
private const val PLAYBACK_DRAWN_LAYER_ID = "ourtrips-playback-drawn"
private const val PLAYBACK_STOPS_SOURCE_ID = "ourtrips-playback-stops"
private const val PLAYBACK_STOPS_LAYER_ID = "ourtrips-playback-stops"
private const val PLAYBACK_STANDARD_SLOT = "middle"
private const val PAPER_LIGHT_HEX = "#FDFDFC"
private const val PAPER_DARK_HEX = "#1A1A18"

/** 增量同步决策结果：指示本次回放帧需要清理还是局部更新哪些 Mapbox 图层。 */
internal data class MapboxPlaybackSyncPlan(
    val removeAll: Boolean = false,
    val syncPlanned: Boolean = false,
    val syncDrawn: Boolean = false,
    val syncStops: Boolean = false,
)

/**
 * 追踪上次同步至 Mapbox Style 的回放快照引用与样式维度，
 * 在 30fps 行驶期间短路未变化的静态规划虚线与站点圆点图层，仅增量更新已行进实线。
 */
internal class MapboxPlaybackLayerTracker {
    private var hasActiveOverlay: Boolean = false
    private var lastStyleRevision: Int = Int.MIN_VALUE
    private var lastIsMapDark: Boolean? = null
    private var lastIsStandard3D: Boolean? = null
    private var lastAccentHex: String? = null
    private var lastPlannedRoute: List<LatLng>? = null
    private var lastDrawnRoute: List<LatLng>? = null
    private var lastStopDots: List<PlaybackStopDot>? = null

    fun diff(
        styleRevision: Int,
        overlay: PlaybackMapOverlay?,
        isMapDark: Boolean,
        isStandard3D: Boolean,
    ): MapboxPlaybackSyncPlan {
        if (overlay == null) {
            val shouldRemove = hasActiveOverlay
            reset(styleRevision)
            return MapboxPlaybackSyncPlan(removeAll = shouldRemove)
        }

        val accentHex = normalizeHex(overlay.tripColorHex)
        val styleOrSlotChanged = !hasActiveOverlay ||
            lastStyleRevision != styleRevision ||
            lastIsStandard3D != isStandard3D
        val accentChanged = styleOrSlotChanged || lastAccentHex != accentHex
        val themeChanged = styleOrSlotChanged || lastIsMapDark != isMapDark

        val syncPlanned = accentChanged || lastPlannedRoute !== overlay.plannedRoute
        val syncDrawn = accentChanged || lastDrawnRoute !== overlay.drawnRoute
        val syncStops = accentChanged || themeChanged || lastStopDots !== overlay.stopDots

        hasActiveOverlay = true
        lastStyleRevision = styleRevision
        lastIsMapDark = isMapDark
        lastIsStandard3D = isStandard3D
        lastAccentHex = accentHex
        lastPlannedRoute = overlay.plannedRoute
        lastDrawnRoute = overlay.drawnRoute
        lastStopDots = overlay.stopDots

        return MapboxPlaybackSyncPlan(
            removeAll = false,
            syncPlanned = syncPlanned,
            syncDrawn = syncDrawn,
            syncStops = syncStops,
        )
    }

    private fun reset(styleRevision: Int) {
        hasActiveOverlay = false
        lastStyleRevision = styleRevision
        lastIsMapDark = null
        lastIsStandard3D = null
        lastAccentHex = null
        lastPlannedRoute = null
        lastDrawnRoute = null
        lastStopDots = null
    }
}

/**
 * 增量同步 Mapbox 逐站回放专用图层（规划虚线、已行进实线、三态站点圆点）。
 * 当 [overlay] 为 null 时彻底移除回放图层与数据源，避免残留影响常态地图。
 */
internal fun syncMapboxPlaybackLayers(
    style: Style,
    styleRevision: Int,
    overlay: PlaybackMapOverlay?,
    isMapDark: Boolean,
    isStandard3D: Boolean,
    tracker: MapboxPlaybackLayerTracker,
) {
    val plan = tracker.diff(
        styleRevision = styleRevision,
        overlay = overlay,
        isMapDark = isMapDark,
        isStandard3D = isStandard3D,
    )
    if (plan.removeAll) {
        clearMapboxPlaybackLayers(style)
        return
    }
    if (overlay == null) return

    val accentHex = normalizeHex(overlay.tripColorHex)
    val paperHex = if (isMapDark) PAPER_DARK_HEX else PAPER_LIGHT_HEX

    if (plan.syncPlanned) {
        syncPlannedRouteLayer(
            style = style,
            plannedRoute = overlay.plannedRoute,
            accentHex = accentHex,
            isStandard3D = isStandard3D,
        )
    }
    if (plan.syncDrawn) {
        syncDrawnRouteLayer(
            style = style,
            drawnRoute = overlay.drawnRoute,
            accentHex = accentHex,
            isStandard3D = isStandard3D,
        )
    }
    if (plan.syncStops) {
        syncStopDotsLayer(
            style = style,
            stopDots = overlay.stopDots,
            accentHex = accentHex,
            paperHex = paperHex,
            isStandard3D = isStandard3D,
        )
    }
}

internal fun clearMapboxPlaybackLayers(style: Style) {
    removePlaybackLayerAndSource(style, PLAYBACK_STOPS_LAYER_ID, PLAYBACK_STOPS_SOURCE_ID)
    removePlaybackLayerAndSource(style, PLAYBACK_DRAWN_LAYER_ID, PLAYBACK_DRAWN_SOURCE_ID)
    removePlaybackLayerAndSource(style, PLAYBACK_PLANNED_LAYER_ID, PLAYBACK_PLANNED_SOURCE_ID)
}

internal fun syncPlannedRouteLayer(
    style: Style,
    plannedRoute: List<LatLng>,
    accentHex: String,
    isStandard3D: Boolean,
) {
    val plannedFc = buildPlaybackLineFeatureCollection(plannedRoute)
    upsertGeoJsonSource(style, PLAYBACK_PLANNED_SOURCE_ID, plannedFc)
    val existingPlanned = style.getLayerAs<LineLayer>(PLAYBACK_PLANNED_LAYER_ID)
    if (existingPlanned != null) {
        existingPlanned.lineColor(accentHex)
    } else {
        style.addLayer(
            lineLayer(PLAYBACK_PLANNED_LAYER_ID, PLAYBACK_PLANNED_SOURCE_ID) {
                lineCap(LineCap.ROUND)
                lineJoin(LineJoin.ROUND)
                lineColor(accentHex)
                lineWidth(2.2)
                lineOpacity(0.32)
                lineEmissiveStrength(1.0)
                lineDasharray(listOf(1.4, 2.4))
                if (isStandard3D) slot(PLAYBACK_STANDARD_SLOT)
            },
        )
    }
}

internal fun syncDrawnRouteLayer(style: Style, drawnRoute: List<LatLng>, accentHex: String, isStandard3D: Boolean) {
    val drawnFc = buildPlaybackLineFeatureCollection(drawnRoute)
    upsertGeoJsonSource(style, PLAYBACK_DRAWN_SOURCE_ID, drawnFc)
    val existingDrawn = style.getLayerAs<LineLayer>(PLAYBACK_DRAWN_LAYER_ID)
    if (existingDrawn != null) {
        existingDrawn.lineColor(accentHex)
    } else {
        style.addLayer(
            lineLayer(PLAYBACK_DRAWN_LAYER_ID, PLAYBACK_DRAWN_SOURCE_ID) {
                lineCap(LineCap.ROUND)
                lineJoin(LineJoin.ROUND)
                lineColor(accentHex)
                lineWidth(3.6)
                lineOpacity(0.95)
                lineEmissiveStrength(1.0)
                if (isStandard3D) slot(PLAYBACK_STANDARD_SLOT)
            },
        )
    }
}

internal fun syncStopDotsLayer(
    style: Style,
    stopDots: List<PlaybackStopDot>,
    accentHex: String,
    paperHex: String,
    isStandard3D: Boolean,
) {
    val stopsFc = buildPlaybackStopsFeatureCollection(stopDots)
    upsertGeoJsonSource(style, PLAYBACK_STOPS_SOURCE_ID, stopsFc)
    val circleColorExpr = Expression.match {
        get("state")
        literal("upcoming")
        literal(paperHex)
        literal(accentHex)
    }
    val circleRadiusExpr = Expression.match {
        get("state")
        literal("current")
        literal(7.5)
        literal("visited")
        literal(5.0)
        literal(4.5)
    }
    val circleStrokeExpr = Expression.match {
        get("state")
        literal("upcoming")
        literal(accentHex)
        literal(paperHex)
    }
    val existingStops = style.getLayerAs<CircleLayer>(PLAYBACK_STOPS_LAYER_ID)
    if (existingStops != null) {
        existingStops.circleColor(circleColorExpr)
        existingStops.circleRadius(circleRadiusExpr)
        existingStops.circleStrokeColor(circleStrokeExpr)
    } else {
        style.addLayer(
            circleLayer(PLAYBACK_STOPS_LAYER_ID, PLAYBACK_STOPS_SOURCE_ID) {
                circleColor(circleColorExpr)
                circleRadius(circleRadiusExpr)
                circleStrokeColor(circleStrokeExpr)
                circleStrokeWidth(2.0)
                circleEmissiveStrength(1.0)
                if (isStandard3D) slot(PLAYBACK_STANDARD_SLOT)
            },
        )
    }
}

internal fun buildPlaybackLineFeatureCollection(points: List<LatLng>): FeatureCollection {
    if (points.size < 2) return FeatureCollection.fromFeatures(emptyList())
    val lngLats = points.map { Point.fromLngLat(it.longitude, it.latitude) }
    return FeatureCollection.fromFeatures(listOf(Feature.fromGeometry(LineString.fromLngLats(lngLats))))
}

internal fun buildPlaybackStopsFeatureCollection(dots: List<PlaybackStopDot>): FeatureCollection {
    val features = dots.map { dot ->
        val feature = Feature.fromGeometry(Point.fromLngLat(dot.coordinate.longitude, dot.coordinate.latitude))
        feature.addStringProperty("state", dot.state.rawValue)
        feature
    }
    return FeatureCollection.fromFeatures(features)
}

private fun upsertGeoJsonSource(style: Style, sourceId: String, featureCollection: FeatureCollection) {
    val existing = style.getSourceAs<GeoJsonSource>(sourceId)
    if (existing != null) {
        existing.featureCollection(featureCollection)
    } else {
        style.addSource(
            geoJsonSource(sourceId) {
                featureCollection(featureCollection)
            },
        )
    }
}

private fun removePlaybackLayerAndSource(style: Style, layerId: String, sourceId: String) {
    if (style.styleLayerExists(layerId)) style.removeStyleLayer(layerId)
    if (style.styleSourceExists(sourceId)) style.removeStyleSource(sourceId)
}

private fun normalizeHex(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return "#3b82f6"
    return if (trimmed.startsWith("#")) trimmed else "#$trimmed"
}
