package cn.yokumi.ourtrips.feature.playback

import cn.yokumi.ourtrips.core.geo.GeoMath
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.core.model.RouteSegment
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.core.ui.tripColorHex
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 逐站回放纯计算编排器（严格对齐 Web `trip-map/player` 与 iOS `TripPlaybackEngine`）：
 * 无 Android 框架或协程依赖，全部逻辑由本地 JVM 单元测试覆盖。
 */
object PlaybackPlanBuilder {
    const val INTRO_DURATION_SEC: Double = 3.0
    const val DAY_BASE_DURATION_SEC: Double = 1.6
    const val DAY_CHAR_DURATION_SEC: Double = 0.03
    const val DAY_MAX_DURATION_SEC: Double = 2.8
    const val STOP_MIN_DURATION_SEC: Double = 3.0
    const val PHOTO_SLOT_DURATION_SEC: Double = 1.5
    const val CHARACTER_DURATION_SEC: Double = 0.12
    const val SHORT_LEG_DURATION_SEC: Double = 1.4
    const val LONG_LEG_DURATION_SEC: Double = 2.4
    const val LONG_LEG_KM: Double = 400.0
    private const val FLIGHT_FALLBACK_THRESHOLD_KM: Double = 1100.0
    private const val FALLBACK_CAR_SPEED_KMH: Double = 75.0
    private const val COVER_LIMIT: Int = 6
    private const val MINUTES_PER_DAY: Int = 1440

    /** 从空间快照与目标旅程构建完整回放计划；旅程无任何时刻时返回 null。 */
    fun buildPlan(trip: TripDTO, snapshot: SpaceSnapshotDTO, availableYears: List<Int>): PlaybackPlan? {
        val placesById = snapshot.places.associateBy { it.id }
        val momentIdSet = trip.momentIds.toHashSet()
        val allTripMoments = snapshot.moments
            .filter { it.id in momentIdSet }
            .sortedBy { it.occurredAt }

        val geoMoments = allTripMoments.filter { moment ->
            val pid = moment.placeId
            pid != null && pid in placesById
        }
        val effectiveMoments = geoMoments.ifEmpty { allTripMoments }
        if (effectiveMoments.isEmpty()) return null

        val stops = effectiveMoments.mapIndexed { idx, moment ->
            val place = moment.placeId?.let(placesById::get)
            val day = DateText.tripDayNumber(dateKey = moment.dateKey, startDate = trip.startDate)
            val hm = DateText.formatTimeHm(moment.occurredAt).ifEmpty { null }
            PlaybackStop(
                id = moment.id,
                stopIndex = idx,
                moment = moment,
                place = place,
                day = day,
                dateKey = moment.dateKey,
                time = hm,
            )
        }

        val uniquePlaceCount = stops.mapNotNull { it.place?.id }.toSet().size
        val segLookup = HashMap<String, RouteSegment>(trip.segments.size)
        for (seg in trip.segments) {
            segLookup["${seg.fromPlaceId}->${seg.toPlaceId}"] = seg
        }
        val straightLookup = HashMap<String, RouteMode>(trip.straightLegs.size)
        for ((from, to, mode) in trip.straightLegs) {
            straightLookup["$from->$to"] = mode
        }

        val legs = ArrayList<PlaybackLeg>((stops.size - 1).coerceAtLeast(0))
        var totalDrivingSec = 0.0
        for (idx in 1 until stops.size) {
            val fromPlace = stops[idx - 1].place
            val toPlace = stops[idx].place
            if (fromPlace == null || toPlace == null) {
                legs.add(
                    PlaybackLeg(
                        fromStopIndex = idx - 1,
                        toStopIndex = idx,
                        mode = RouteMode.CAR,
                        line = PlaybackMeasuredLine.Empty,
                        distanceKm = 0.0,
                        headingDegrees = 0.0,
                    ),
                )
                continue
            }

            val fromCoord = LatLng(latitude = fromPlace.latitude, longitude = fromPlace.longitude)
            val toCoord = LatLng(latitude = toPlace.latitude, longitude = toPlace.longitude)
            if (fromPlace.id == toPlace.id) {
                legs.add(
                    PlaybackLeg(
                        fromStopIndex = idx - 1,
                        toStopIndex = idx,
                        mode = RouteMode.CAR,
                        line = PlaybackMeasuredLine.fromCoordinates(listOf(fromCoord)),
                        distanceKm = 0.0,
                        headingDegrees = 0.0,
                    ),
                )
                continue
            }

            val key = "${fromPlace.id}->${toPlace.id}"
            val dist = GeoMath.distanceKm(from = fromCoord, to = toCoord)
            val cachedSeg = segLookup[key]
            if (cachedSeg != null) {
                val rawCoords = GeoMath.coordinates(cachedSeg)
                val coords = if (rawCoords.size >= 2) {
                    rawCoords
                } else if (cachedSeg.mode == RouteMode.PLANE || cachedSeg.mode == RouteMode.FERRY) {
                    GeoMath.greatCircleArc(from = fromCoord, to = toCoord)
                } else {
                    listOf(fromCoord, toCoord)
                }
                legs.add(
                    PlaybackLeg(
                        fromStopIndex = idx - 1,
                        toStopIndex = idx,
                        mode = cachedSeg.mode,
                        line = PlaybackMeasuredLine.fromCoordinates(coords),
                        distanceKm = if (cachedSeg.distanceKm > 0.0) cachedSeg.distanceKm else dist,
                        headingDegrees = GeoMath.bearingDegrees(from = fromCoord, to = toCoord),
                    ),
                )
                if (cachedSeg.mode == RouteMode.CAR) {
                    totalDrivingSec += if (cachedSeg.durationSec > 0.0) {
                        cachedSeg.durationSec
                    } else {
                        (dist / FALLBACK_CAR_SPEED_KMH) * 3600.0
                    }
                }
            } else {
                val mode = straightLookup[key] ?: if (dist > FLIGHT_FALLBACK_THRESHOLD_KM) {
                    RouteMode.PLANE
                } else {
                    RouteMode.CAR
                }
                val coords = if (mode == RouteMode.PLANE || mode == RouteMode.FERRY) {
                    GeoMath.greatCircleArc(from = fromCoord, to = toCoord)
                } else {
                    listOf(fromCoord, toCoord)
                }
                legs.add(
                    PlaybackLeg(
                        fromStopIndex = idx - 1,
                        toStopIndex = idx,
                        mode = mode,
                        line = PlaybackMeasuredLine.fromCoordinates(coords),
                        distanceKm = dist,
                        headingDegrees = GeoMath.bearingDegrees(from = fromCoord, to = toCoord),
                    ),
                )
                if (mode == RouteMode.CAR) {
                    totalDrivingSec += (dist / FALLBACK_CAR_SPEED_KMH) * 3600.0
                }
            }
        }

        val drivingHours = (totalDrivingSec / 3600.0 * 10.0).roundToInt() / 10.0
        val stopBaseDrawnRoutes = buildStopBaseRoutes(stops = stops, legs = legs)
        val plannedRoutePoints = stopBaseDrawnRoutes.lastOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?: stops.mapNotNull { it.coordinate }
        val slides = buildSlides(stops = stops)
        val covers = pickCovers(stops = stops, limit = COVER_LIMIT)
        val colorHex = tripColorHex(trip = trip, allYears = availableYears)
        val summaryStats = buildSummaryStats(
            trip = trip,
            stopsCount = stops.size,
            uniquePlaceCount = uniquePlaceCount,
            drivingHours = drivingHours,
        )

        return PlaybackPlan(
            trip = trip,
            isOrganization = snapshot.space.isOrganization,
            spaceName = snapshot.space.name,
            tripColorHex = colorHex,
            stops = stops,
            legs = legs,
            slides = slides,
            covers = covers,
            drivingHours = drivingHours,
            uniquePlaceCount = uniquePlaceCount,
            stopBaseDrawnRoutes = stopBaseDrawnRoutes,
            plannedRoutePoints = plannedRoutePoints,
            summaryStats = summaryStats,
        )
    }

    /** 构造 `Intro -> Day Opener(每天首站前) -> Stop... -> Summary` 幻灯片序列。 */
    fun buildSlides(stops: List<PlaybackStop>): List<PlaybackSlide> {
        val result = ArrayList<PlaybackSlide>(stops.size + 4)
        result.add(PlaybackSlide.Intro)
        var lastDay: Int? = null
        for (stop in stops) {
            if (lastDay != stop.day) {
                val uniqueNames = ArrayList<String>()
                for (candidate in stops) {
                    if (candidate.day != stop.day) continue
                    val name = candidate.shortPlaceName ?: continue
                    if (name !in uniqueNames) uniqueNames.add(name)
                }
                result.add(
                    PlaybackSlide.Day(
                        day = stop.day,
                        dateKey = stop.dateKey,
                        placeNames = uniqueNames,
                        firstStopIndex = stop.stopIndex,
                    ),
                )
                lastDay = stop.day
            }
            result.add(PlaybackSlide.Stop(stopIndex = stop.stopIndex))
        }
        result.add(PlaybackSlide.Summary)
        return result
    }

    /** 三轮代表性封面选图：每日首图 → 其余站点首图 → 其余附加图（去重，上限 [limit]）。 */
    fun pickCovers(stops: List<PlaybackStop>, limit: Int = COVER_LIMIT): List<MediaDTO> {
        val seenDays = HashSet<Int>()
        val seenIds = HashSet<String>()
        val picks = ArrayList<MediaDTO>(limit)

        for (stop in stops) {
            val first = stop.images.firstOrNull() ?: continue
            if (seenDays.add(stop.day) && seenIds.add(first.id)) {
                picks.add(first)
                if (picks.size >= limit) return picks
            }
        }
        for (stop in stops) {
            val first = stop.images.firstOrNull() ?: continue
            if (seenIds.add(first.id)) {
                picks.add(first)
                if (picks.size >= limit) return picks
            }
        }
        for (stop in stops) {
            for (img in stop.images) {
                if (seenIds.add(img.id)) {
                    picks.add(img)
                    if (picks.size >= limit) return picks
                }
            }
        }
        return picks
    }

    /** 预计算每个站点索引对应的累计已绘制路径，避免每帧重复拼接历史轨迹。 */
    fun buildStopBaseRoutes(stops: List<PlaybackStop>, legs: List<PlaybackLeg>): List<List<LatLng>> {
        if (stops.isEmpty()) return emptyList()
        val result = ArrayList<List<LatLng>>(stops.size)
        val cumulative = ArrayList<LatLng>()
        stops[0].coordinate?.let(cumulative::add)
        result.add(cumulative.toList())

        for (idx in 1 until stops.size) {
            legs.getOrNull(idx - 1)?.let { leg ->
                val legCoords = leg.line.coordinates
                if (legCoords.isNotEmpty()) {
                    if (cumulative.isEmpty()) {
                        cumulative.addAll(legCoords)
                    } else {
                        for (i in 1 until legCoords.size) {
                            cumulative.add(legCoords[i])
                        }
                    }
                }
            }
            stops[idx].coordinate?.let { pt ->
                if (cumulative.lastOrNull() != pt) {
                    cumulative.add(pt)
                }
            }
            result.add(cumulative.toList())
        }
        return result
    }

    /** 每日开篇停留时长（秒）。 */
    fun dayDuration(placeNames: List<String>): Double {
        val charCount = placeNames.sumOf { it.length }
        return min(DAY_BASE_DURATION_SEC + charCount * DAY_CHAR_DURATION_SEC, DAY_MAX_DURATION_SEC)
    }

    /** 站点正文与照片基础停留时长（秒）。 */
    fun baseStopDuration(stop: PlaybackStop): Double {
        val photoDur = stop.images.size * PHOTO_SLOT_DURATION_SEC
        val textDur = stop.moment.text.length * CHARACTER_DURATION_SEC
        return max(STOP_MIN_DURATION_SEC, max(photoDur, textDur))
    }

    /** 段间行驶动画时长（秒）：按 400km 平方根平滑插值至 `1.4s..2.4s`。 */
    fun legDuration(distanceKm: Double): Double {
        val ratio = (distanceKm / LONG_LEG_KM).coerceIn(0.0, 1.0)
        return SHORT_LEG_DURATION_SEC + (LONG_LEG_DURATION_SEC - SHORT_LEG_DURATION_SEC) * sqrt(ratio)
    }

    /** 余弦缓入缓出曲线。 */
    fun easeInOut(t: Double): Double {
        val clamped = t.coerceIn(0.0, 1.0)
        return (1.0 - cos(PI * clamped)) / 2.0
    }

    /** 沿行驶段线性插值实时时钟（支持同日与跨午夜 1 晚，对齐 Web `getClock` 与 iOS `interpolatedClock`）。 */
    fun interpolateClock(from: PlaybackStop, to: PlaybackStop, fraction: Double): PlaybackClock {
        if (fraction >= 1.0) {
            return PlaybackClock(day = to.day, dateKey = to.dateKey, time = to.time)
        }
        val nights = to.day - from.day
        val startMin = parseMinutes(from.time)
        val endMin = parseMinutes(to.time)
        if (fraction <= 0.0 ||
            nights !in 0..1 ||
            startMin == null ||
            endMin == null ||
            endMin + nights * MINUTES_PER_DAY < startMin
        ) {
            return PlaybackClock(day = from.day, dateKey = from.dateKey, time = from.time)
        }
        val totalMin = floor(startMin + (endMin + nights * MINUTES_PER_DAY - startMin) * fraction).toInt()
        val clockMin = totalMin % MINUTES_PER_DAY
        val formatted = String.format(Locale.ROOT, "%d:%02d", clockMin / 60, clockMin % 60)
        val target = if (totalMin >= MINUTES_PER_DAY) to else from
        return PlaybackClock(day = target.day, dateKey = target.dateKey, time = formatted)
    }

    /** 构建总结页数字指标列表（与 iOS `summaryStats` 口径一致）。 */
    fun buildSummaryStats(
        trip: TripDTO,
        stopsCount: Int,
        uniquePlaceCount: Int,
        drivingHours: Double,
    ): List<PlaybackSummaryStat> {
        val intFmt = NumberFormat.getIntegerInstance(Locale.US)
        val list = mutableListOf(
            PlaybackSummaryStat(intFmt.format(trip.dayCount), PlaybackStatKind.DAYS),
            PlaybackSummaryStat(intFmt.format(stopsCount), PlaybackStatKind.MOMENTS),
            PlaybackSummaryStat(intFmt.format(max(uniquePlaceCount, trip.placeIds.size)), PlaybackStatKind.PLACES),
            PlaybackSummaryStat(intFmt.format(trip.photoCount), PlaybackStatKind.PHOTOS),
        )
        if (trip.drivingKm > 0.0) {
            list.add(PlaybackSummaryStat(intFmt.format(trip.drivingKm.roundToInt()), PlaybackStatKind.DRIVING_KM))
            if (drivingHours >= 0.1) {
                val rounded = drivingHours.roundToInt()
                val hrText = if (abs(drivingHours - rounded) < 0.05) {
                    rounded.toString()
                } else {
                    String.format(Locale.ROOT, "%.1f", drivingHours)
                }
                list.add(PlaybackSummaryStat(hrText, PlaybackStatKind.DRIVING_HOURS))
            }
        } else if (trip.totalKm > 0.0) {
            list.add(PlaybackSummaryStat(intFmt.format(trip.totalKm.roundToInt()), PlaybackStatKind.TOTAL_KM))
        }
        return list
    }

    /** 格式化倍速展示文案（`1×`、`1.5×`、`2×`）。 */
    fun formatSpeedLabel(speed: Double): String {
        val rounded = speed.roundToInt()
        return if (abs(speed - rounded) < 0.01) {
            "$rounded×"
        } else {
            String.format(Locale.ROOT, "%.1f×", speed)
        }
    }

    private fun parseMinutes(hm: String?): Int? {
        if (hm.isNullOrBlank()) return null
        val parts = hm.split(":")
        if (parts.size != 2) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return hour * 60 + minute
    }
}
