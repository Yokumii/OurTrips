package cn.yokumi.ourtrips.feature.playback.export

import android.graphics.Bitmap
import android.graphics.Canvas
import cn.yokumi.ourtrips.core.geo.LatLng

/** 单帧外部 3D 底图渲染请求（供 Mapbox Snapshotter 使用）。 */
internal data class BasemapFrameRequest(
    val camera: VideoCamera,
    val plannedRoute: List<LatLng>,
    val drawnRoute: List<LatLng>,
    val stops: List<Pair<Int, LatLng>>,
    val activeTip: LatLng?,
    val activePlaceLabel: LatLng?,
    val timeoutMs: Long = 6_000L,
)

/** 外部 3D 底图帧及其由地图引擎精确反投影的画布坐标。 */
internal data class ExternalMapFrame(
    val mapBitmap: Bitmap,
    val plannedRoute: List<CanvasPoint?>,
    val drawnRoute: List<CanvasPoint?>,
    val stopPoints: Map<Int, CanvasPoint>,
    val activeTip: CanvasPoint?,
    val activePlaceLabel: CanvasPoint?,
) {
    fun recycle() {
        if (!mapBitmap.isRecycled) {
            mapBitmap.recycle()
        }
    }
}

/**
 * 离屏视频导出底图提供者统一契约：
 * - Tier 1（[BasemapTier.MAPBOX_3D_SNAPSHOT]）通过 [renderFrame] 输出带精确 3D 反投影坐标的帧位图；
 * - Tier 2（[BasemapTier.MAPBOX_RASTER_TILES]）与 Tier 3（[BasemapTier.VECTOR_FOOTPRINT]）
 *   直接通过 [drawBackdrop] 绘制到合成器复用画布，避免额外整帧位图拷贝。
 */
internal interface BasemapFrameProvider {
    val tier: BasemapTier

    /** 预热底图资源（加载样式 / 预取瓦片）；失败返回 false 以触发降级。 */
    suspend fun prepare(initialCamera: VideoCamera): Boolean

    /** 渲染外部 3D 地图帧；仅 Tier 1 实现非空返回。 */
    suspend fun renderFrame(request: BasemapFrameRequest): ExternalMapFrame? = null

    /** 直接向目标画布绘制底图背景（Tier 2 / Tier 3 使用）。 */
    fun drawBackdrop(canvas: Canvas, camera: VideoCamera) = Unit

    /** 取消正在进行的异步渲染或网络请求。 */
    fun cancel()

    /** 释放 Native 句柄与缓存位图。 */
    fun release()
}
