package cn.yokumi.ourtrips.core.model

import cn.yokumi.ourtrips.core.geo.LatLng

/** 回放地图上站点圆点的三态（未到达 / 已途经 / 当前站）。 */
enum class PlaybackStopDotState(val rawValue: String) {
    UPCOMING("upcoming"),
    VISITED("visited"),
    CURRENT("current"),
}

/** 回放地图上的站点圆点。 */
data class PlaybackStopDot(val coordinate: LatLng, val state: PlaybackStopDotState)

/** 回放地图上当前站的悬浮地名标签。 */
data class PlaybackStopLabel(val coordinate: LatLng, val text: String)

/** 回放驱动地图相机的两类指令：全行程概览与动态跟随（含 3D 飞越模式）。 */
sealed interface PlaybackCameraCommand {
    data class Overview(val points: List<LatLng>) : PlaybackCameraCommand

    data class Follow(val tip: LatLng, val stretch: List<LatLng>, val headingDegrees: Double, val flyover: Boolean) :
        PlaybackCameraCommand
}

/** 回放相机更新的过渡语义。 */
enum class PlaybackCameraTransition {
    /** 切页 / 模式切换：较长缓动，且强制重新接管用户拖拽后的自动跟随。 */
    SLIDE_CHANGE,

    /** 行驶中跟拍：短缓动，若用户已手动拖拽则跳过。 */
    FOLLOW_TICK,
}

/** 单一不可变回放相机事件，替代切页与跟拍双 revision 字段以消除相机动画竞态。 */
data class PlaybackCameraEvent(
    val revision: Int,
    val command: PlaybackCameraCommand,
    val transition: PlaybackCameraTransition,
)

/** 回放底部卡片首帧测量完成前的保守默认留白高度（dp）。 */
const val DEFAULT_PLAYBACK_BOTTOM_INSET_DP = 240f

/**
 * 供 `MapboxTravelMap` 与 `VectorFootprintMap` 共同消费的不可变回放地图叠层快照。
 * 放在 `core/model` 作为共享契约，避免 `feature/playback` 与 `feature/map` 横向依赖。
 */
data class PlaybackMapOverlay(
    val tripColorHex: String,
    val plannedRoute: List<LatLng>,
    val drawnRoute: List<LatLng>,
    val activeTip: LatLng?,
    val activeMode: RouteMode,
    val stopDots: List<PlaybackStopDot>,
    val activeStopLabel: PlaybackStopLabel?,
    val cameraEvent: PlaybackCameraEvent,
)
