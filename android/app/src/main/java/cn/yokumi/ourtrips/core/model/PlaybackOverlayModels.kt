package cn.yokumi.ourtrips.core.model

import cn.yokumi.ourtrips.core.geo.LatLng

/** 回放地图上站点圆点的三态（未到达 / 已途经 / 当前站）。 */
enum class PlaybackStopDotState(val rawValue: String) {
    UPCOMING("upcoming"),
    VISITED("visited"),
    CURRENT("current"),
}

/** 回放地图上的站点圆点。 */
data class PlaybackStopDot(val id: String, val coordinate: LatLng, val name: String, val state: PlaybackStopDotState)

/** 回放地图上当前站的悬浮地名标签。 */
data class PlaybackStopLabel(val coordinate: LatLng, val text: String)

/** 回放驱动地图相机的两类指令：全行程概览与动态跟随（含 3D 飞越模式）。 */
sealed interface PlaybackCameraCommand {
    data class Overview(val points: List<LatLng>) : PlaybackCameraCommand

    data class Follow(
        val tip: LatLng,
        val stretch: List<LatLng>,
        val headingDegrees: Double,
        val flyover: Boolean,
        val snap: Boolean,
    ) : PlaybackCameraCommand
}

/**
 * 供 `MapboxTravelMap` 与 `VectorFootprintMap` 共同消费的不可变回放地图叠层快照。
 * 放在 `core/model` 作为共享契约，避免 `feature/playback` 与 `feature/map` 横向依赖。
 */
data class PlaybackMapOverlay(
    val tripId: String,
    val tripColorHex: String,
    val plannedRoute: List<LatLng>,
    val drawnRoute: List<LatLng>,
    val activeTip: LatLng?,
    val activeMode: RouteMode,
    val activeHeadingDegrees: Double,
    val stopDots: List<PlaybackStopDot>,
    val activeStopLabel: PlaybackStopLabel?,
    val cameraCommand: PlaybackCameraCommand,
    val cameraCommandRevision: Int,
    val slideChangeRevision: Int,
    val bottomInsetHintDp: Float,
    val isFlyover: Boolean,
)
