package cn.yokumi.ourtrips.feature.playback.export

import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.feature.playback.PlaybackPlanBuilder
import cn.yokumi.ourtrips.feature.playback.PlaybackSlide
import cn.yokumi.ourtrips.feature.playback.PlaybackStop
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** 章节标题格式化器（剥离 Android `Context` 依赖，便于纯 JVM 单测与多语言注入）。 */
data class TripVideoChapterLabels(val dayTitle: (day: Int, dateLabel: String) -> String, val summaryTitle: String) {
    companion object {
        fun default(locale: Locale = Locale.getDefault()): TripVideoChapterLabels {
            val isZh = locale.language == "zh"
            return TripVideoChapterLabels(
                dayTitle = { day, dateLabel ->
                    if (isZh) "第 $day 天 · $dateLabel" else "Day $day · $dateLabel"
                },
                summaryTitle = if (isZh) "旅程回顾" else "Trip Recap",
            )
        }
    }
}

/**
 * 确定性 30fps 视频时间轴规划器（复用 [PlaybackPlanBuilder] 的站点/路段/累计轨迹计算，
 * 并严格对齐 iOS `TripVideoPlan` 的节奏时长与章节目录规则）。
 */
object TripVideoPlanBuilder {
    const val INTRO_DURATION_SEC: Double = 2.8
    const val SUMMARY_HOLD_DURATION_SEC: Double = 3.5
    const val STOP_MIN_DURATION_SEC: Double = 2.8
    const val STOP_MAX_DURATION_SEC: Double = 9.0
    const val PHOTO_SLOT_DURATION_SEC: Double = 1.5
    const val CHARACTER_DURATION_SEC: Double = 0.095
    const val SHORT_LEG_DURATION_SEC: Double = 1.25
    const val LONG_LEG_DURATION_SEC: Double = 2.15
    const val LONG_LEG_KM: Double = 400.0
    private const val COVER_LIMIT: Int = 4
    private const val MIN_SPEED: Double = 0.5
    private const val MAX_SPEED: Double = 3.0

    fun build(
        trip: TripDTO,
        snapshot: SpaceSnapshotDTO,
        availableYears: List<Int>,
        speed: Double,
        locale: Locale = Locale.getDefault(),
        chapterLabels: TripVideoChapterLabels = TripVideoChapterLabels.default(locale),
    ): TripVideoPlan? {
        val basePlan = PlaybackPlanBuilder.buildPlan(
            trip = trip,
            snapshot = snapshot,
            availableYears = availableYears,
        ) ?: return null

        val clampedSpeed = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        val stops = basePlan.stops
        val legs = basePlan.legs
        val covers = PlaybackPlanBuilder.pickCovers(stops = stops, limit = COVER_LIMIT)

        val segments = ArrayList<TripVideoTimelineSegment>(stops.size + 2)
        val chapters = ArrayList<TripVideoChapter>()
        var cursor = 0.0

        val introDur = INTRO_DURATION_SEC / clampedSpeed
        segments.add(
            TripVideoTimelineSegment(
                slide = PlaybackSlide.Intro,
                startTimeSec = cursor,
                durationSec = introDur,
                arrivalDelaySec = 0.0,
                arrivalLegIndex = null,
            ),
        )
        chapters.add(
            TripVideoChapter(
                id = "intro",
                seconds = 0,
                title = trip.title,
            ),
        )
        cursor += introDur

        var lastRecordedDay: Int? = null
        for (stop in stops) {
            if (lastRecordedDay != stop.day) {
                val datePart = DateText.formatDate(stop.dateKey, includeYear = false, locale = locale)
                val weekdayPart = DateText.weekday(stop.dateKey, locale = locale)
                val dateLabel = if (weekdayPart.isNotEmpty()) "$datePart $weekdayPart" else datePart
                chapters.add(
                    TripVideoChapter(
                        id = "day-${stop.day}-${stop.stopIndex}",
                        seconds = floor(cursor).toInt().coerceAtLeast(0),
                        title = chapterLabels.dayTitle(stop.day, dateLabel),
                    ),
                )
                lastRecordedDay = stop.day
            }

            val incomingLeg = if (stop.stopIndex > 0) legs.getOrNull(stop.stopIndex - 1) else null
            val hasArrivalLeg = incomingLeg != null && !incomingLeg.isZeroLength
            val arrivalDur = if (hasArrivalLeg) {
                legDuration(incomingLeg.distanceKm) / clampedSpeed
            } else {
                0.0
            }
            val baseDur = baseStopDuration(stop) / clampedSpeed
            val totalStopDur = arrivalDur + baseDur

            segments.add(
                TripVideoTimelineSegment(
                    slide = PlaybackSlide.Stop(stopIndex = stop.stopIndex),
                    startTimeSec = cursor,
                    durationSec = totalStopDur,
                    arrivalDelaySec = arrivalDur,
                    arrivalLegIndex = if (hasArrivalLeg) stop.stopIndex - 1 else null,
                ),
            )
            cursor += totalStopDur
        }

        chapters.add(
            TripVideoChapter(
                id = "summary",
                seconds = floor(cursor).toInt().coerceAtLeast(0),
                title = chapterLabels.summaryTitle,
            ),
        )
        segments.add(
            TripVideoTimelineSegment(
                slide = PlaybackSlide.Summary,
                startTimeSec = cursor,
                durationSec = SUMMARY_HOLD_DURATION_SEC,
                arrivalDelaySec = 0.0,
                arrivalLegIndex = null,
            ),
        )
        cursor += SUMMARY_HOLD_DURATION_SEC

        val dateRange = DateText.formatDateRange(
            startDate = trip.startDate,
            endDate = trip.endDate,
            locale = locale,
        )

        return TripVideoPlan(
            trip = trip,
            spaceName = basePlan.spaceName,
            isOrganization = basePlan.isOrganization,
            tripColorHex = basePlan.tripColorHex,
            stops = stops,
            legs = legs,
            covers = covers,
            plannedRoute = basePlan.plannedRoutePoints,
            stopBaseRoutes = basePlan.stopBaseDrawnRoutes,
            segments = segments,
            chapters = chapters,
            totalDurationSec = cursor,
            summaryStats = basePlan.summaryStats,
            dateRangeText = dateRange,
        )
    }

    internal fun baseStopDuration(stop: PlaybackStop): Double {
        val photoDur = stop.images.size * PHOTO_SLOT_DURATION_SEC
        val textDur = stop.moment.text.length * CHARACTER_DURATION_SEC
        return min(STOP_MAX_DURATION_SEC, max(STOP_MIN_DURATION_SEC, max(photoDur, textDur)))
    }

    internal fun legDuration(distanceKm: Double): Double {
        val ratio = (distanceKm / LONG_LEG_KM).coerceIn(0.0, 1.0)
        return SHORT_LEG_DURATION_SEC + (LONG_LEG_DURATION_SEC - SHORT_LEG_DURATION_SEC) * sqrt(ratio)
    }
}
