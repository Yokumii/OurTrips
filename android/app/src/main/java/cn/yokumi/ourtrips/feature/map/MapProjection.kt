package cn.yokumi.ourtrips.feature.map

import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.PlaybackCameraCommand
import cn.yokumi.ourtrips.core.model.PlaybackMapOverlay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/** 地理包围盒（西/东/南/北）。 */
data class MapBounds(val west: Double, val east: Double, val south: Double, val north: Double)

/** 屏幕坐标点（像素）。 */
data class ScreenPoint(val x: Float, val y: Float)

/** 视图变换：基础投影之上叠加捏合缩放与平移。 */
data class MapTransform(val scale: Float = 1f, val offsetX: Float = 0f, val offsetY: Float = 0f)

/** 地图投影与相机让位所需的像素边距（由界面层按 `LocalDensity` 从 dp 换算后传入）。 */
data class MapViewportPadding(
    val canvasPx: Float = DEFAULT_CANVAS_PADDING_PX,
    val topControlsPx: Float = 86f,
    val bottomControlsPx: Float = 126f,
    val sidePx: Float = 44f,
    val centerVerticalShiftPx: Float = 40f,
    val minFitSpanPx: Float = 18f,
    val minFitWidthPx: Float = 120f,
    val minFitHeightPx: Float = 140f,
) {
    companion object {
        const val DEFAULT_CANVAS_PADDING_PX: Float = 24f
    }
}

/**
 * 矢量足迹地图的投影，移植自 iOS VectorFootprintMapView：
 * 以中国范围（或与地点包围盒的并集）为基准，按可用面积等比缩放并居中，
 * 用户手势在基准投影之上叠加 scale/offset。
 */
object MapProjection {

    private const val DEFAULT_WEST = 73.5
    private const val DEFAULT_EAST = 135.0
    private const val DEFAULT_SOUTH = 18.0
    private const val DEFAULT_NORTH = 53.5

    /** 中国默认包围盒 ∪ 地点包围盒（外扩 25%），与 iOS baseBounds 一致。 */
    fun baseBounds(places: List<PlaceDTO>): MapBounds {
        var west = DEFAULT_WEST
        var east = DEFAULT_EAST
        var south = DEFAULT_SOUTH
        var north = DEFAULT_NORTH
        if (places.isNotEmpty()) {
            val lngs = places.map { it.longitude }
            val lats = places.map { it.latitude }
            val minLng = lngs.min()
            val maxLng = lngs.max()
            val minLat = lats.min()
            val maxLat = lats.max()
            val padLng = max((maxLng - minLng) * 0.25, 2.5)
            val padLat = max((maxLat - minLat) * 0.25, 2.0)
            west = min(west, minLng - padLng)
            east = max(east, maxLng + padLng)
            south = min(south, minLat - padLat)
            north = max(north, maxLat + padLat)
        }
        return MapBounds(west = west, east = east, south = south, north = north)
    }

    /** 不含手势变换的基准投影：内容等比适配画布（留 [paddingPx] 边距）并居中。 */
    fun baseProject(
        bounds: MapBounds,
        width: Float,
        height: Float,
        lng: Double,
        lat: Double,
        paddingPx: Float = MapViewportPadding.DEFAULT_CANVAS_PADDING_PX,
    ): ScreenPoint {
        val cosLat = midCosLat(bounds)
        val spanX = max((bounds.east - bounds.west) * cosLat, 1.0)
        val spanY = max(bounds.north - bounds.south, 1.0)

        val availW = max(1f, width - paddingPx * 2)
        val availH = max(1f, height - paddingPx * 2)
        val baseScale = min(availW / spanX.toFloat(), availH / spanY.toFloat())

        val contentW = (spanX * baseScale).toFloat()
        val contentH = (spanY * baseScale).toFloat()
        val baseX = (width - contentW) / 2f + ((lng - bounds.west) * cosLat * baseScale).toFloat()
        val baseY = (height - contentH) / 2f + ((bounds.north - lat) * baseScale).toFloat()
        return ScreenPoint(baseX, baseY)
    }

    /** 含手势变换的完整投影。 */
    fun project(
        bounds: MapBounds,
        width: Float,
        height: Float,
        transform: MapTransform,
        lng: Double,
        lat: Double,
        paddingPx: Float = MapViewportPadding.DEFAULT_CANVAS_PADDING_PX,
    ): ScreenPoint {
        val base = baseProject(bounds, width, height, lng, lat, paddingPx)
        val cx = width / 2f
        val cy = height / 2f
        val sx = (base.x - cx) * transform.scale + cx + transform.offsetX
        val sy = (base.y - cy) * transform.scale + cy + transform.offsetY
        return ScreenPoint(sx, sy)
    }

    /** 屏幕坐标反解为经纬度（预留给后续坐标拾取功能，当前未接入界面）。 */
    fun unproject(
        bounds: MapBounds,
        width: Float,
        height: Float,
        transform: MapTransform,
        x: Float,
        y: Float,
        paddingPx: Float = MapViewportPadding.DEFAULT_CANVAS_PADDING_PX,
    ): LatLng {
        val cosLat = midCosLat(bounds)
        val spanX = max((bounds.east - bounds.west) * cosLat, 1.0)
        val spanY = max(bounds.north - bounds.south, 1.0)

        val availW = max(1f, width - paddingPx * 2)
        val availH = max(1f, height - paddingPx * 2)
        val baseScale = min(availW / spanX.toFloat(), availH / spanY.toFloat())

        val contentW = (spanX * baseScale).toFloat()
        val contentH = (spanY * baseScale).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        val baseX = (x - transform.offsetX - cx) / transform.scale + cx
        val baseY = (y - transform.offsetY - cy) / transform.scale + cy

        val lng = bounds.west + (baseX - (width - contentW) / 2f) / (cosLat * baseScale).toFloat()
        val lat = bounds.north - (baseY - (height - contentH) / 2f) / baseScale
        return LatLng(
            latitude = lat.coerceIn(-85.0, 85.0),
            longitude = lng.coerceIn(-180.0, 180.0),
        )
    }

    /** 把指定经纬度置于画布中心所需的变换（按 [viewportPadding] 向上微移以给底部控件让位）。 */
    fun centerOn(
        bounds: MapBounds,
        width: Float,
        height: Float,
        target: LatLng,
        targetScale: Float,
        viewportPadding: MapViewportPadding = MapViewportPadding(),
    ): MapTransform {
        val base = baseProject(bounds, width, height, target.longitude, target.latitude, viewportPadding.canvasPx)
        val cx = width / 2f
        val cy = height / 2f
        return MapTransform(
            scale = targetScale,
            offsetX = -(base.x - cx) * targetScale,
            offsetY = -(base.y - cy) * targetScale - viewportPadding.centerVerticalShiftPx,
        )
    }

    /** 调整变换使一组点尽量铺满可视区（避开顶部与底部悬浮控件区域）。 */
    fun fitBounds(
        bounds: MapBounds,
        width: Float,
        height: Float,
        points: List<LatLng>,
        currentScale: Float,
        viewportPadding: MapViewportPadding = MapViewportPadding(),
    ): MapTransform {
        if (points.isEmpty()) return MapTransform(scale = currentScale)
        if (points.size == 1) {
            return centerOn(
                bounds = bounds,
                width = width,
                height = height,
                target = points.first(),
                targetScale = max(currentScale, 3.2f),
                viewportPadding = viewportPadding,
            )
        }
        val basePoints = points.map {
            baseProject(bounds, width, height, it.longitude, it.latitude, viewportPadding.canvasPx)
        }
        val minX = basePoints.minOf { it.x }
        val maxX = basePoints.maxOf { it.x }
        val minY = basePoints.minOf { it.y }
        val maxY = basePoints.maxOf { it.y }

        val spanX = max(maxX - minX, viewportPadding.minFitSpanPx)
        val spanY = max(maxY - minY, viewportPadding.minFitSpanPx)
        val topPad = viewportPadding.topControlsPx
        val bottomPad = max(viewportPadding.bottomControlsPx, height * 0.38f)
        val sidePad = viewportPadding.sidePx
        val availW = max(viewportPadding.minFitWidthPx, width - sidePad * 2)
        val availH = max(viewportPadding.minFitHeightPx, height - topPad - bottomPad)

        val rawScale = min(availW / spanX, availH / spanY) * 0.88f
        val targetScale = rawScale.coerceIn(0.85f, 10.0f)

        val midX = (minX + maxX) / 2f
        val midY = (minY + maxY) / 2f
        val cx = width / 2f
        val cy = height / 2f
        val visibleCenterY = topPad + availH / 2f
        return MapTransform(
            scale = targetScale,
            offsetX = -(midX - cx) * targetScale,
            offsetY = -(midY - cy) * targetScale + (visibleCenterY - cy),
        )
    }

    /** 逐站回放相机适配（支持 Overview 与镜像 Follow，对齐 iOS `VectorFootprintMapView.applyPlaybackCamera`）。 */
    fun playbackTransform(
        overlay: PlaybackMapOverlay,
        bounds: MapBounds,
        width: Float,
        height: Float,
        currentScale: Float,
        topPadPx: Float,
        bottomPadPx: Float,
        viewportPadding: MapViewportPadding = MapViewportPadding(),
    ): MapTransform {
        if (width <= 0f || height <= 0f) return MapTransform(scale = currentScale)
        val clampedBottom = bottomPadPx.coerceIn(viewportPadding.bottomControlsPx, height * 0.56f)
        return when (val command = overlay.cameraCommand) {
            is PlaybackCameraCommand.Overview -> fitPlaybackBounds(
                bounds = bounds,
                width = width,
                height = height,
                points = command.points,
                topPadPx = topPadPx,
                bottomPadPx = clampedBottom,
                currentScale = currentScale,
                viewportPadding = viewportPadding,
            )

            is PlaybackCameraCommand.Follow -> {
                val tip = command.tip
                val isSpread = command.stretch.any {
                    abs(it.latitude - tip.latitude) > 1e-5 || abs(it.longitude - tip.longitude) > 1e-5
                }
                if (isSpread) {
                    val mirrored = ArrayList<LatLng>(command.stretch.size * 2 + 1)
                    mirrored.add(tip)
                    for (c in command.stretch) {
                        mirrored.add(c)
                        mirrored.add(
                            LatLng(
                                latitude = (2.0 * tip.latitude - c.latitude).coerceIn(-85.0, 85.0),
                                longitude = (2.0 * tip.longitude - c.longitude).coerceIn(-180.0, 180.0),
                            ),
                        )
                    }
                    fitPlaybackBounds(
                        bounds = bounds,
                        width = width,
                        height = height,
                        points = mirrored,
                        topPadPx = topPadPx,
                        bottomPadPx = clampedBottom,
                        currentScale = currentScale,
                        viewportPadding = viewportPadding,
                    )
                } else {
                    val base = baseProject(bounds, width, height, tip.longitude, tip.latitude, viewportPadding.canvasPx)
                    val targetScale = max(currentScale, 3.2f)
                    val cx = width / 2f
                    val cy = height / 2f
                    val visibleCenterY = topPadPx + max(80f, height - topPadPx - clampedBottom) / 2f
                    MapTransform(
                        scale = targetScale,
                        offsetX = -(base.x - cx) * targetScale,
                        offsetY = -(base.y - cy) * targetScale + (visibleCenterY - cy),
                    )
                }
            }
        }
    }

    /** 按回放卡片让位边距将一组坐标适配到画布可视区。 */
    fun fitPlaybackBounds(
        bounds: MapBounds,
        width: Float,
        height: Float,
        points: List<LatLng>,
        topPadPx: Float,
        bottomPadPx: Float,
        currentScale: Float,
        viewportPadding: MapViewportPadding = MapViewportPadding(),
    ): MapTransform {
        if (points.isEmpty()) return MapTransform(scale = currentScale)
        val basePoints = points.map {
            baseProject(bounds, width, height, it.longitude, it.latitude, viewportPadding.canvasPx)
        }
        val minX = basePoints.minOf { it.x }
        val maxX = basePoints.maxOf { it.x }
        val minY = basePoints.minOf { it.y }
        val maxY = basePoints.maxOf { it.y }

        val spanX = max(maxX - minX, viewportPadding.minFitSpanPx)
        val spanY = max(maxY - minY, viewportPadding.minFitSpanPx)
        val availW = max(viewportPadding.minFitWidthPx, width - viewportPadding.sidePx * 2f)
        val availH = max(viewportPadding.minFitWidthPx, height - topPadPx - bottomPadPx)

        val rawScale = min(availW / spanX, availH / spanY) * 0.85f
        val targetScale = rawScale.coerceIn(0.85f, 10.0f)

        val midX = (minX + maxX) / 2f
        val midY = (minY + maxY) / 2f
        val cx = width / 2f
        val cy = height / 2f
        val visibleCenterY = topPadPx + availH / 2f
        return MapTransform(
            scale = targetScale,
            offsetX = -(midX - cx) * targetScale,
            offsetY = -(midY - cy) * targetScale + (visibleCenterY - cy),
        )
    }

    /** 手势缩放的上限与 iOS 相同：0.75x–16x。 */
    fun clampScale(value: Float): Float = value.coerceIn(0.75f, 16f)

    private fun midCosLat(bounds: MapBounds): Double =
        max(0.25, cos(((bounds.south + bounds.north) / 2.0) * Math.PI / 180.0))
}
