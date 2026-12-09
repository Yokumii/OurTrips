package cn.yokumi.ourtrips.core.data.preferences

import kotlin.math.abs

/** 逐站回放的持久化偏好（倍速与 3D 飞越视角，对齐 Web `SPEEDS = [1, 1.5, 2]` 与 iOS `TripPlaybackEngine`）。 */
data class PlaybackSettings(val speed: Double = DEFAULT_SPEED, val isFlyover: Boolean = false) {
    companion object {
        const val DEFAULT_SPEED: Double = 1.0
        val SUPPORTED_SPEEDS: List<Double> = listOf(1.0, 1.5, 2.0)
        val Default: PlaybackSettings = PlaybackSettings()

        fun normalizeSpeed(value: Double?): Double =
            SUPPORTED_SPEEDS.firstOrNull { abs(it - (value ?: DEFAULT_SPEED)) < 0.01 } ?: DEFAULT_SPEED
    }
}
