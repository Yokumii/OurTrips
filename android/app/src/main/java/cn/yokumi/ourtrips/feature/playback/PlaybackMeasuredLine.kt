package cn.yokumi.ourtrips.feature.playback

import cn.yokumi.ourtrips.core.geo.GeoMath
import cn.yokumi.ourtrips.core.geo.LatLng
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.tan

/** 沿墨卡托投影线采样得到的瞬时进度结果。 */
data class MeasuredLineWalk(val passed: List<LatLng>, val tip: LatLng, val headingDegrees: Double)

/**
 * 在 Web Mercator 平面上按弧长预测量折线长度，确保不同纬度下回放轨迹与交通徽标保持视觉匀速
 * （对齐 Web `route-drawer.ts` 与 iOS `PlaybackMeasuredLine`）。
 */
data class PlaybackMeasuredLine(
    val coordinates: List<LatLng>,
    val segmentLengths: List<Double>,
    val totalLength: Double,
) {
    val isZeroLength: Boolean
        get() = totalLength <= ZERO_LENGTH_EPSILON

    /** 沿折线行走 [fraction]（`0.0..1.0`），返回已走折线、当前前端坐标与段航向角。 */
    fun walk(fraction: Double): MeasuredLineWalk? {
        val first = coordinates.firstOrNull() ?: return null
        if (coordinates.size == 1 || isZeroLength) {
            return MeasuredLineWalk(passed = listOf(first), tip = first, headingDegrees = 0.0)
        }
        val share = fraction.coerceIn(0.0, 1.0)
        var remaining = share * totalLength
        var seg = 0
        while (seg < segmentLengths.lastIndex && remaining > segmentLengths[seg]) {
            remaining -= segmentLengths[seg]
            seg += 1
        }
        if (share >= 1.0) {
            seg = segmentLengths.lastIndex.coerceAtLeast(0)
        }
        val start = coordinates[seg]
        val end = coordinates[(seg + 1).coerceAtMost(coordinates.lastIndex)]
        val segLen = segmentLengths[seg]
        val ratio = if (share >= 1.0 || segLen <= SEGMENT_EPSILON) {
            1.0
        } else {
            (remaining / segLen).coerceIn(0.0, 1.0)
        }
        val tip = LatLng(
            latitude = start.latitude + (end.latitude - start.latitude) * ratio,
            longitude = start.longitude + (end.longitude - start.longitude) * ratio,
        )
        val passed = ArrayList<LatLng>(seg + 2)
        for (i in 0..seg) {
            passed.add(coordinates[i])
        }
        val last = passed.lastOrNull()
        if (last != null && (
                abs(last.latitude - tip.latitude) > TIP_DEDUP_EPSILON ||
                    abs(last.longitude - tip.longitude) > TIP_DEDUP_EPSILON
                )
        ) {
            passed.add(tip)
        }
        val heading = GeoMath.bearingDegrees(from = start, to = end)
        return MeasuredLineWalk(passed = passed, tip = tip, headingDegrees = heading)
    }

    companion object {
        private const val MAX_MERCATOR_LAT = 85.051129
        private const val ZERO_LENGTH_EPSILON = 1e-9
        private const val SEGMENT_EPSILON = 1e-12
        private const val TIP_DEDUP_EPSILON = 1e-7

        val Empty: PlaybackMeasuredLine = PlaybackMeasuredLine(
            coordinates = emptyList(),
            segmentLengths = emptyList(),
            totalLength = 0.0,
        )

        fun fromCoordinates(coordinates: List<LatLng>): PlaybackMeasuredLine {
            if (coordinates.size < 2) {
                return PlaybackMeasuredLine(
                    coordinates = coordinates,
                    segmentLengths = emptyList(),
                    totalLength = 0.0,
                )
            }
            val projected = coordinates.map(::toMercator)
            val lengths = ArrayList<Double>(coordinates.size - 1)
            var sum = 0.0
            for (idx in 1 until projected.size) {
                val d = hypot(
                    projected[idx].first - projected[idx - 1].first,
                    projected[idx].second - projected[idx - 1].second,
                )
                lengths.add(d)
                sum += d
            }
            return PlaybackMeasuredLine(
                coordinates = coordinates,
                segmentLengths = lengths,
                totalLength = sum,
            )
        }

        private fun toMercator(coord: LatLng): Pair<Double, Double> {
            val clamped = coord.latitude.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT)
            val rad = clamped * PI / 180.0
            val y = ln(tan(PI / 4.0 + rad / 2.0)) * 180.0 / PI
            return coord.longitude to y
        }
    }
}
