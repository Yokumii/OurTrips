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

/**
 * 同步 Mapbox 逐站回放专用图层（规划虚线、已行进实线、三态站点圆点）。
 * 当 [overlay] 为 null 时彻底移除回放图层与数据源，避免残留影响常态地图。
 */
internal fun syncMapboxPlaybackLayers(
    style: Style,
    overlay: PlaybackMapOverlay?,
    isMapDark: Boolean,
    isStandard3D: Boolean,
) {
    if (overlay == null) {
        removePlaybackLayerAndSource(style, PLAYBACK_STOPS_LAYER_ID, PLAYBACK_STOPS_SOURCE_ID)
        removePlaybackLayerAndSource(style, PLAYBACK_DRAWN_LAYER_ID, PLAYBACK_DRAWN_SOURCE_ID)
        removePlaybackLayerAndSource(style, PLAYBACK_PLANNED_LAYER_ID, PLAYBACK_PLANNED_SOURCE_ID)
        return
    }

    val accentHex = normalizeHex(overlay.tripColorHex)
    val paperHex = if (isMapDark) PAPER_DARK_HEX else PAPER_LIGHT_HEX

    val plannedFc = buildPlaybackLineFeatureCollection(overlay.plannedRoute)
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

    val drawnFc = buildPlaybackLineFeatureCollection(overlay.drawnRoute)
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

    val stopsFc = buildPlaybackStopsFeatureCollection(overlay.stopDots)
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
