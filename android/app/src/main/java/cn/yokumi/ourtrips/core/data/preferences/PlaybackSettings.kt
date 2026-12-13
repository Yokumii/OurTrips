package cn.yokumi.ourtrips.core.data.preferences

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** 逐站回放的持久化偏好（倍速与 3D 飞越视角，对齐 Web `SPEEDS = [1, 1.5, 2]` 与 iOS `TripPlaybackEngine`）。 */
data class PlaybackSettings(val speed: Double = DEFAULT_SPEED, val isFlyover: Boolean = false) {
    companion object {
        const val DEFAULT_SPEED: Double = 1.0
        val SUPPORTED_SPEEDS: List<Double> = listOf(1.0, 1.5, 2.0)
        val Default: PlaybackSettings = PlaybackSettings()

        fun normalizeSpeed(value: Double?): Double =
            SUPPORTED_SPEEDS.firstOrNull { abs(it - (value ?: DEFAULT_SPEED)) < 0.01 } ?: DEFAULT_SPEED

        /** 格式化倍速展示文案（`1×`、`1.5×`、`2×`）。 */
        fun formatSpeedLabel(speed: Double): String {
            val rounded = speed.roundToInt()
            return if (abs(speed - rounded) < 0.01) {
                "$rounded×"
            } else {
                String.format(Locale.ROOT, "%.1f×", speed)
            }
        }
    }
}
