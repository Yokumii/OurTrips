package cn.yokumi.ourtrips.feature.review

import cn.yokumi.ourtrips.core.geo.CityBoundary
import cn.yokumi.ourtrips.core.geo.FogOfWar
import cn.yokumi.ourtrips.core.geo.FogOfWarResult
import cn.yokumi.ourtrips.core.geo.GeoMath
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.CostKind
import cn.yokumi.ourtrips.core.model.CostVerdict
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.core.model.SpaceMemberDTO
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.spending.SpendingMath
import cn.yokumi.ourtrips.core.spending.SpendingTotal
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.core.text.RegionText
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** 顶部统计卡片的数据项类型：严格区分各币种，绝不跨币种求和。 */
sealed interface ReviewHeroStat {
    val key: String

    data class Moments(val count: Int) : ReviewHeroStat {
        override val key: String = "moments"
    }

    data class Photos(val count: Int) : ReviewHeroStat {
        override val key: String = "photos"
    }

    data class ActiveDays(val count: Int) : ReviewHeroStat {
        override val key: String = "days"
    }

    data class Cities(val count: Int) : ReviewHeroStat {
        override val key: String = "cities"
    }

    data class DrivingKm(val km: Int) : ReviewHeroStat {
        override val key: String = "driving-km"
    }

    data class TripKm(val km: Int) : ReviewHeroStat {
        override val key: String = "trip-km"
    }

    data class CnySpending(val amountRounded: Long) : ReviewHeroStat {
        override val key: String = "spend-CNY"
    }

    data class ForeignSpending(val currency: String, val total: Double) : ReviewHeroStat {
        override val key: String = "spend-$currency"
    }
}

/** 「人生」模式下「每一年」表格的一行摘要。 */
data class ReviewLifeYearRow(val year: Int, val moments: Int, val days: Int, val cities: Int, val trips: Int)

/** 365 天日历墙的单个自然日状态。 */
data class ReviewMosaicDay(
    val dateKey: String,
    val dayOfMonth: Int,
    val hasRecords: Boolean,
    val hasPhoto: Boolean,
    val hasWords: Boolean,
    val inTrip: Boolean,
    val prevInTrip: Boolean,
    val nextInTrip: Boolean,
)

/** 365 天日历墙的单月数据行。 */
data class ReviewMosaicMonth(val month: Int, val totalMoments: Int, val days: List<ReviewMosaicDay>)

/** 单年 365 天日历墙的完整预计算数据。 */
data class ReviewYearMosaicData(val year: Int, val totalActiveDays: Int, val months: List<ReviewMosaicMonth>)

/** 高光时刻拼图布局。 */
enum class ReviewHighlightLayout {
    SINGLE,
    GRID,
    STRIPS,
}

/** 高光时刻类型。 */
enum class ReviewHighlightKind {
    FIRST,
    BUSIEST,
    STREAK,
    LAST,
}

/** 单年高光时刻卡片模型。 */
data class ReviewHighlightItem(
    val id: String,
    val kind: ReviewHighlightKind,
    val textTitle: String?,
    val count: Int,
    val layout: ReviewHighlightLayout,
    val photos: List<MediaDTO>,
    val dateKey: String,
)

/** 餐厅菜单分组：招牌 / 家常 / 避雷。 */
enum class ReviewFoodCourseKind {
    SIGNATURE,
    DAILY,
    AVOID,
}

/** 菜单中的单道菜品记录。 */
data class ReviewFoodDish(
    val moment: MomentDTO,
    val customTitle: String?,
    val displayCity: String,
    val perPersonAmount: Double?,
    val peopleCount: Int,
    val currency: String,
    val thumb: MediaDTO?,
)

/** 菜单的一个菜品分组。 */
data class ReviewFoodCourse(val kind: ReviewFoodCourseKind, val isAvoid: Boolean, val items: List<ReviewFoodDish>)

/** 餐厅菜单完整数据。 */
data class ReviewFoodMenuData(
    val yearSpanLabel: String,
    val total: Int,
    val citiesCount: Int,
    val courses: List<ReviewFoodCourse>,
)

/** 旅程轨迹卡片的预计算模型。 */
data class ReviewTripCardData(
    val trip: TripDTO,
    val cover: MediaDTO?,
    val routeGlyphLines: List<List<LatLng>>,
    val shortDateLabel: String,
)

/** 组织空间成员的「同行贡献」行模型。 */
data class ReviewMemberContribution(
    val member: SpaceMemberDTO,
    val moments: Int,
    val photos: Int,
    val spendingTotals: List<SpendingTotal>,
    val share: Float,
)

/** 回顾 Tab 的完整只读视图模型（纯 Kotlin，零 Compose 依赖）。 */
data class ReviewUiState(
    val selectedYear: Int?,
    val spaceName: String,
    val isOrganization: Boolean,
    val memberCount: Int,
    val availableYears: List<Int>,
    val filteredMoments: List<MomentDTO>,
    val filteredTrips: List<TripDTO>,
    val filteredBills: List<BillDTO>,
    val collageMedia: List<MediaDTO>,
    val visitedCoordinates: List<LatLng>,
    val fogResult: FogOfWarResult,
    val totalDays: Int,
    val cityCount: Int,
    val drivingKm: Int,
    val totalKm: Int,
    val positiveSpendingTotals: List<SpendingTotal>,
    val heroStats: List<ReviewHeroStat>,
    val lifeYearRows: List<ReviewLifeYearRow>,
    val yearMosaic: ReviewYearMosaicData?,
    val highlightItems: List<ReviewHighlightItem>,
    val tripCards: List<ReviewTripCardData>,
    val totalTripDays: Int,
    val foodMenu: ReviewFoodMenuData,
    val memberContributions: List<ReviewMemberContribution>,
) {
    val isLife: Boolean
        get() = selectedYear == null

    val isEmpty: Boolean
        get() = filteredMoments.isEmpty() && filteredTrips.isEmpty()
}

/** 连续记录区间计算结果。 */
data class StreakResult(val startKey: String, val length: Int)

/**
 * 回顾 Tab 纯统计与几何推导引擎，口径与 iOS `ReviewTabView.swift` 保持 1:1 一致。
 */
object ReviewModel {

    private const val SPENDING_EPSILON = 0.004
    private const val MIN_MEMBER_SHARE = 0.06f
    private const val MAX_COLLAGE_MEDIA = 12
    private const val MAX_STREAK_STRIP_DAYS = 7

    fun compute(
        snapshot: SpaceSnapshotDTO,
        indexes: SnapshotIndexes,
        cities: List<CityBoundary>,
        requestedYear: Int?,
    ): ReviewUiState {
        val availableYears = indexes.availableYears
        val selectedYear = requestedYear?.takeIf { it in availableYears }
        val isLife = selectedYear == null
        val yearPrefix = selectedYear?.let { "$it-" }

        val filteredMoments = (
            if (yearPrefix != null) {
                snapshot.moments.filter { it.dateKey.startsWith(yearPrefix) }
            } else {
                snapshot.moments
            }
            ).sortedBy { it.occurredAt }

        val filteredTrips = if (yearPrefix != null) {
            snapshot.trips.filter { it.startDate.startsWith(yearPrefix) }
        } else {
            snapshot.trips
        }

        val filteredBills = if (yearPrefix != null) {
            snapshot.bills.filter { it.dateKey.startsWith(yearPrefix) }
        } else {
            snapshot.bills
        }

        val allMedia = filteredMoments.flatMap { it.media }
        val visitedCoordinates = filteredMoments.mapNotNull { moment ->
            moment.placeId?.let { indexes.placesById[it] }?.let { place ->
                LatLng(latitude = place.latitude, longitude = place.longitude)
            }
        }

        val fogResult = computeReviewFog(cities, visitedCoordinates)
        val cityCount = if (fogResult.citiesCount > 0) {
            fogResult.citiesCount
        } else {
            filteredMoments.mapNotNull { m -> m.placeId?.let { indexes.placesById[it]?.city } }
                .filter { it.isNotEmpty() }
                .toSet()
                .size
        }

        val totalDays = filteredMoments.map { it.dateKey }.toSet().size
        val drivingKm = filteredTrips.sumOf { it.drivingKm }.roundToInt()
        val totalKm = filteredTrips.sumOf { it.totalKm }.roundToInt()
        val positiveSpendingTotals = SpendingMath.aggregateSpending(filteredMoments, filteredBills)
            .filter { it.total > SPENDING_EPSILON }

        val heroStats = buildHeroStats(
            momentsCount = filteredMoments.size,
            photosCount = allMedia.size,
            totalDays = totalDays,
            cityCount = cityCount,
            drivingKm = drivingKm,
            totalKm = totalKm,
            spendingTotals = positiveSpendingTotals,
        )

        val lifeYearRows = if (isLife) {
            buildLifeYearRows(snapshot, indexes.placesById, availableYears)
        } else {
            emptyList()
        }

        val yearMosaic = selectedYear?.let { year ->
            buildYearMosaic(year = year, moments = filteredMoments, trips = filteredTrips, totalActiveDays = totalDays)
        }

        val highlightItems = if (!isLife) {
            buildHighlights(moments = filteredMoments, placesById = indexes.placesById)
        } else {
            emptyList()
        }

        val tripCards = filteredTrips.map { trip ->
            val cover = trip.momentIds.firstNotNullOfOrNull { id -> indexes.momentsById[id]?.media?.firstOrNull() }
            ReviewTripCardData(
                trip = trip,
                cover = cover,
                routeGlyphLines = buildRouteGlyphLines(trip, indexes.placesById),
                shortDateLabel = formatShortTripDate(trip.startDate, isLife = isLife),
            )
        }

        val foodMenu = buildFoodMenu(
            moments = filteredMoments,
            placesById = indexes.placesById,
            isLife = isLife,
            selectedYear = selectedYear,
            availableYears = availableYears,
        )

        val memberContributions = if (snapshot.space.isOrganization) {
            buildMemberContributions(
                members = snapshot.members,
                filteredMoments = filteredMoments,
                filteredBills = filteredBills,
            )
        } else {
            emptyList()
        }

        return ReviewUiState(
            selectedYear = selectedYear,
            spaceName = snapshot.space.name,
            isOrganization = snapshot.space.isOrganization,
            memberCount = snapshot.members.size,
            availableYears = availableYears,
            filteredMoments = filteredMoments,
            filteredTrips = filteredTrips,
            filteredBills = filteredBills,
            collageMedia = allMedia.take(MAX_COLLAGE_MEDIA),
            visitedCoordinates = visitedCoordinates,
            fogResult = fogResult,
            totalDays = totalDays,
            cityCount = cityCount,
            drivingKm = drivingKm,
            totalKm = totalKm,
            positiveSpendingTotals = positiveSpendingTotals,
            heroStats = heroStats,
            lifeYearRows = lifeYearRows,
            yearMosaic = yearMosaic,
            highlightItems = highlightItems,
            tripCards = tripCards,
            totalTripDays = filteredTrips.sumOf { it.dayCount },
            foodMenu = foodMenu,
            memberContributions = memberContributions,
        )
    }

    /** 按坐标合并重复地点权重后再算雾效，结果与逐条时刻累加完全一致且避免重复多边形判定。 */
    private fun computeReviewFog(cities: List<CityBoundary>, coordinates: List<LatLng>): FogOfWarResult {
        if (cities.isEmpty() || coordinates.isEmpty()) {
            return FogOfWarResult(citiesCount = 0, provincesCount = 0, weights = emptyMap(), topCities = emptyList())
        }
        val grouped = LinkedHashMap<Pair<Double, Double>, Int>()
        for (coord in coordinates) {
            val key = coord.longitude to coord.latitude
            grouped[key] = (grouped[key] ?: 0) + 1
        }
        return FogOfWar.computeFogOfWar(
            cities = cities,
            weightedCoordinates = grouped.entries.map { it.key to it.value },
        )
    }

    private fun buildHeroStats(
        momentsCount: Int,
        photosCount: Int,
        totalDays: Int,
        cityCount: Int,
        drivingKm: Int,
        totalKm: Int,
        spendingTotals: List<SpendingTotal>,
    ): List<ReviewHeroStat> = buildList {
        add(ReviewHeroStat.Moments(momentsCount))
        add(ReviewHeroStat.Photos(photosCount))
        add(ReviewHeroStat.ActiveDays(totalDays))
        add(ReviewHeroStat.Cities(cityCount))
        if (totalKm > 0) {
            if (drivingKm > 0) {
                add(ReviewHeroStat.DrivingKm(drivingKm))
            } else {
                add(ReviewHeroStat.TripKm(totalKm))
            }
        }
        for (item in spendingTotals) {
            if (item.currency == "CNY") {
                add(ReviewHeroStat.CnySpending(item.total.roundToLong()))
            } else {
                add(ReviewHeroStat.ForeignSpending(currency = item.currency, total = item.total))
            }
        }
    }

    private fun buildLifeYearRows(
        snapshot: SpaceSnapshotDTO,
        placesById: Map<String, PlaceDTO>,
        availableYears: List<Int>,
    ): List<ReviewLifeYearRow> = availableYears.map { year ->
        val prefix = "$year-"
        val ym = snapshot.moments.filter { it.dateKey.startsWith(prefix) }
        val yt = snapshot.trips.filter { it.startDate.startsWith(prefix) }
        val days = ym.map { it.dateKey }.toSet().size
        val cities = ym.mapNotNull { m -> m.placeId?.let { placesById[it]?.city } }
            .filter { it.isNotEmpty() }
            .toSet()
            .size
        ReviewLifeYearRow(year = year, moments = ym.size, days = days, cities = cities, trips = yt.size)
    }

    internal fun buildYearMosaic(
        year: Int,
        moments: List<MomentDTO>,
        trips: List<TripDTO>,
        totalActiveDays: Int,
    ): ReviewYearMosaicData {
        val byDay = moments.groupBy { it.dateKey }
        val tripRanges = trips.map { it.startDate to it.endDate }

        fun isTripDay(dateKey: String): Boolean = tripRanges.any { (start, end) -> dateKey in start..end }

        val months = (1..12).map { month ->
            val daysCount = DateText.daysInMonth(year, month)
            var monthTotal = 0
            val days = (1..daysCount).map { day ->
                val dateKey = String.format(Locale.ROOT, "%04d-%02d-%02d", year, month, day)
                val prevKey = if (day > 1) String.format(Locale.ROOT, "%04d-%02d-%02d", year, month, day - 1) else null
                val nextKey = if (day < daysCount) {
                    String.format(Locale.ROOT, "%04d-%02d-%02d", year, month, day + 1)
                } else {
                    null
                }
                val list = byDay[dateKey].orEmpty()
                monthTotal += list.size
                val hasPhoto = list.any { it.media.isNotEmpty() }
                val hasWords = list.isNotEmpty() && !hasPhoto
                ReviewMosaicDay(
                    dateKey = dateKey,
                    dayOfMonth = day,
                    hasRecords = list.isNotEmpty(),
                    hasPhoto = hasPhoto,
                    hasWords = hasWords,
                    inTrip = isTripDay(dateKey),
                    prevInTrip = prevKey?.let(::isTripDay) ?: false,
                    nextInTrip = nextKey?.let(::isTripDay) ?: false,
                )
            }
            ReviewMosaicMonth(month = month, totalMoments = monthTotal, days = days)
        }
        return ReviewYearMosaicData(year = year, totalActiveDays = totalActiveDays, months = months)
    }

    internal fun buildHighlights(
        moments: List<MomentDTO>,
        placesById: Map<String, PlaceDTO>,
    ): List<ReviewHighlightItem> {
        if (moments.isEmpty()) return emptyList()
        val byDay = moments.groupBy { it.dateKey }
        val sortedDayKeys = byDay.keys.sorted()
        val busiest = byDay.entries.maxWithOrNull(
            compareBy<Map.Entry<String, List<MomentDTO>>> { it.value.size }.thenBy { it.key },
        )
        val first = moments.first()
        val last = moments.last()
        val streak = computeLongestStreak(sortedDayKeys)

        return buildList {
            add(
                ReviewHighlightItem(
                    id = "first",
                    kind = ReviewHighlightKind.FIRST,
                    textTitle = momentTitleOrPlace(first, placesById),
                    count = 1,
                    layout = ReviewHighlightLayout.SINGLE,
                    photos = first.media.take(1),
                    dateKey = first.dateKey,
                ),
            )

            if (busiest != null && busiest.value.size > 1) {
                add(
                    ReviewHighlightItem(
                        id = "busiest",
                        kind = ReviewHighlightKind.BUSIEST,
                        textTitle = null,
                        count = busiest.value.size,
                        layout = ReviewHighlightLayout.GRID,
                        photos = busiest.value.flatMap { it.media }.take(4),
                        dateKey = busiest.key,
                    ),
                )
            }

            if (streak.length > 1) {
                val stripPhotos = buildList {
                    val limit = min(streak.length, MAX_STREAK_STRIP_DAYS)
                    for (offset in 0 until limit) {
                        val dk = DateText.addDays(streak.startKey, offset) ?: continue
                        val firstPhoto = byDay[dk]?.firstNotNullOfOrNull { it.media.firstOrNull() }
                        if (firstPhoto != null) add(firstPhoto)
                    }
                }
                add(
                    ReviewHighlightItem(
                        id = "streak",
                        kind = ReviewHighlightKind.STREAK,
                        textTitle = null,
                        count = streak.length,
                        layout = ReviewHighlightLayout.STRIPS,
                        photos = stripPhotos,
                        dateKey = streak.startKey,
                    ),
                )
            }

            if (last.id != first.id) {
                add(
                    ReviewHighlightItem(
                        id = "last",
                        kind = ReviewHighlightKind.LAST,
                        textTitle = momentTitleOrPlace(last, placesById),
                        count = 1,
                        layout = ReviewHighlightLayout.SINGLE,
                        photos = last.media.take(1),
                        dateKey = last.dateKey,
                    ),
                )
            }
        }
    }

    /** 按 GMT 解析 `dateKey` 计算最长连续自然日长度（输入须为已排序去重的日期键列表）。 */
    fun computeLongestStreak(sortedDayKeys: List<String>): StreakResult {
        val first = sortedDayKeys.firstOrNull() ?: return StreakResult(startKey = "", length = 0)
        var bestStart = first
        var bestLen = 1
        var runStart = first
        var runLen = 1
        for (i in 1 until sortedDayKeys.size) {
            val diff = DateText.daysBetween(sortedDayKeys[i - 1], sortedDayKeys[i])
            if (diff == 1) {
                runLen += 1
                if (runLen > bestLen) {
                    bestLen = runLen
                    bestStart = runStart
                }
            } else {
                runStart = sortedDayKeys[i]
                runLen = 1
            }
        }
        return StreakResult(startKey = bestStart, length = bestLen)
    }

    private fun momentTitleOrPlace(moment: MomentDTO, placesById: Map<String, PlaceDTO>): String? = when {
        moment.text.isNotEmpty() -> moment.text.take(20)
        else -> moment.placeId?.let { placesById[it]?.name }?.takeIf { it.isNotEmpty() }
    }

    internal fun buildFoodMenu(
        moments: List<MomentDTO>,
        placesById: Map<String, PlaceDTO>,
        isLife: Boolean,
        selectedYear: Int?,
        availableYears: List<Int>,
    ): ReviewFoodMenuData {
        val foodMoments = moments.filter { moment ->
            val cost = moment.cost ?: return@filter false
            cost.kind == CostKind.FOOD || cost.verdict != null
        }
        val citiesCount = foodMoments
            .mapNotNull { m -> m.placeId?.let { placesById[it]?.city } }
            .map(RegionText::stripCitySuffix)
            .filter { it.isNotEmpty() }
            .toSet()
            .size

        fun toDish(moment: MomentDTO): ReviewFoodDish {
            val place = moment.placeId?.let { placesById[it] }
            val cost = moment.cost!!
            val itemsTitle = cost.items.filter { it.isNotBlank() }.joinToString("、")
            val customTitle = when {
                itemsTitle.isNotEmpty() -> itemsTitle
                !place?.name.isNullOrEmpty() -> place.name
                else -> null
            }
            val rawCity = place?.city?.let(RegionText::stripCitySuffix).orEmpty()
            val displayCity = if (rawCity.isNotEmpty() && (customTitle == null || !customTitle.contains(rawCity))) {
                rawCity
            } else {
                ""
            }
            val peopleCount = max(1, cost.people ?: 1)
            val perPersonAmount = cost.amount?.takeIf { it > 0.0 }?.let { it / peopleCount.toDouble() }
            return ReviewFoodDish(
                moment = moment,
                customTitle = customTitle,
                displayCity = displayCity,
                perPersonAmount = perPersonAmount,
                peopleCount = peopleCount,
                currency = cost.currency,
                thumb = moment.media.firstOrNull(),
            )
        }

        val signature = foodMoments.filter { it.cost?.verdict == CostVerdict.GOOD }.map(::toDish)
        val daily = foodMoments.filter { it.cost?.verdict == CostVerdict.OK || it.cost?.verdict == null }.map(::toDish)
        val avoid = foodMoments.filter { it.cost?.verdict == CostVerdict.BAD }.map(::toDish)

        val courses = listOf(
            ReviewFoodCourse(kind = ReviewFoodCourseKind.SIGNATURE, isAvoid = false, items = signature),
            ReviewFoodCourse(kind = ReviewFoodCourseKind.DAILY, isAvoid = false, items = daily),
            ReviewFoodCourse(kind = ReviewFoodCourseKind.AVOID, isAvoid = true, items = avoid),
        ).filter { it.items.isNotEmpty() }

        val yearSpanLabel = if (isLife) {
            val sorted = availableYears.sorted()
            val first = sorted.firstOrNull()
            val last = sorted.lastOrNull()
            when {
                first != null && last != null -> if (first == last) "$first" else "$first–$last"
                else -> "OurTrips"
            }
        } else {
            selectedYear?.toString().orEmpty()
        }

        return ReviewFoodMenuData(
            yearSpanLabel = yearSpanLabel,
            total = foodMoments.size,
            citiesCount = citiesCount,
            courses = courses,
        )
    }

    /**
     * 旅程封面卡片上的白色路线剪影坐标集合（对齐 iOS `TripRouteGlyphView`）：
     * 若存在地面段，剥离首尾 `PLANE` 航段，避免长途航班将目的地精细轨迹压缩成一条直线；
     * 若无路线段几何数据，回退到 `trip.placeIds` 坐标连线。
     */
    fun buildRouteGlyphLines(trip: TripDTO, placesById: Map<String, PlaceDTO>): List<List<LatLng>> {
        val validSegs = trip.segments.mapNotNull { seg ->
            val coords = GeoMath.coordinates(seg)
            if (coords.size >= 2) seg.mode to coords else null
        }
        if (validSegs.isNotEmpty()) {
            val firstPlane = validSegs.indexOfFirst { it.first == RouteMode.PLANE }
            val lastPlane = validSegs.indexOfLast { it.first == RouteMode.PLANE }
            val interior = if (firstPlane >= 0) {
                val startIdx = firstPlane + 1
                val endIdx = if (firstPlane == lastPlane) validSegs.size else lastPlane
                if (startIdx < endIdx) validSegs.subList(startIdx, endIdx) else emptyList()
            } else {
                validSegs
            }
            return (interior.ifEmpty { validSegs }).map { it.second }
        }
        val pts = trip.placeIds.mapNotNull { placesById[it] }
            .map { LatLng(latitude = it.latitude, longitude = it.longitude) }
        return if (pts.size >= 2) listOf(pts) else emptyList()
    }

    internal fun formatShortTripDate(dateKey: String, isLife: Boolean): String {
        val parts = dateKey.split("-").mapNotNull { it.toIntOrNull() }
        if (parts.size != 3) return dateKey
        return if (isLife) "${parts[0]}.${parts[1]}.${parts[2]}" else "${parts[1]}.${parts[2]}"
    }

    private fun buildMemberContributions(
        members: List<SpaceMemberDTO>,
        filteredMoments: List<MomentDTO>,
        filteredBills: List<BillDTO>,
    ): List<ReviewMemberContribution> {
        if (members.isEmpty()) return emptyList()
        val raw = members.map { member ->
            val ms = filteredMoments.filter { it.authorId == member.userId }
            val bs = filteredBills.filter { it.authorId == member.userId }
            val photos = ms.sumOf { it.media.size }
            val totals = SpendingMath.aggregateSpending(ms, bs).filter { it.total > SPENDING_EPSILON }
            Triple(member, ms.size to photos, totals)
        }.sortedByDescending { it.second.first }

        val maxMoments = max(1, raw.firstOrNull()?.second?.first ?: 1)
        return raw.map { (member, counts, totals) ->
            val share = max(MIN_MEMBER_SHARE, counts.first.toFloat() / maxMoments.toFloat())
            ReviewMemberContribution(
                member = member,
                moments = counts.first,
                photos = counts.second,
                spendingTotals = totals,
                share = share,
            )
        }
    }
}

/** 足迹版图投影坐标点（像素空间）。 */
data class FootprintPoint(val x: Float, val y: Float)

/** 足迹版图可见经纬度包围盒。 */
data class FootprintBounds(val west: Double, val south: Double, val east: Double, val north: Double)

/**
 * 足迹版图投影与点选命中工具（对齐 iOS `FootprintProjection`）：
 * 支持「自动聚焦到访范围（最小跨度 6.5°×4.5° + 8% 边距）」与「全国（73.5°–135°, 18°–53.5°）」切换，
 * 并提供可逆 `project`/`unproject` 及点亮城市多边形 + 触控半径命中测试。
 */
class FootprintProjection private constructor(
    val west: Double,
    val east: Double,
    val south: Double,
    val north: Double,
    val squeeze: Double,
    val scale: Double,
    val ox: Double,
    val oy: Double,
) {
    val visibleLonLatBounds: FootprintBounds
        get() {
            if (scale <= 0.0) return FootprintBounds(west, south, east, north)
            val marginX = (ox / scale) / squeeze
            val marginY = oy / scale
            return FootprintBounds(
                west = west - marginX,
                south = south - marginY,
                east = east + marginX,
                north = north + marginY,
            )
        }

    fun project(lng: Double, lat: Double): FootprintPoint = FootprintPoint(
        x = (ox + (lng - west) * squeeze * scale).toFloat(),
        y = (oy + (north - lat) * scale).toFloat(),
    )

    fun unproject(x: Float, y: Float): Pair<Double, Double> {
        if (scale <= 0.0) return west to north
        val lng = west + (x.toDouble() - ox) / (scale * squeeze)
        val lat = north - (y.toDouble() - oy) / scale
        return lng to lat
    }

    /** 先用射线法精确命中点亮城市多边形，未命中时回退到 [touchRadiusPx] 内最近的已点亮城市中心。 */
    fun hitTestLitCity(
        x: Float,
        y: Float,
        cities: List<CityBoundary>,
        weights: Map<String, Int>,
        touchRadiusPx: Float,
    ): String? {
        val (lng, lat) = unproject(x, y)
        val litCities = cities.filter { weights[it.id] != null }
        if (litCities.isEmpty()) return null

        for (city in litCities) {
            if (lng < city.west || lng > city.east || lat < city.south || lat > city.north) continue
            for (polygon in city.polygons) {
                val outer = polygon.firstOrNull() ?: continue
                if (ringContains(outer, lng, lat)) {
                    val inHole = polygon.drop(1).any { ringContains(it, lng, lat) }
                    if (!inHole) return city.id
                }
            }
        }

        var closestId: String? = null
        var bestDist = touchRadiusPx
        for (city in litCities) {
            val center = project((city.west + city.east) / 2.0, (city.south + city.north) / 2.0)
            val dist = hypot(center.x - x, center.y - y)
            if (dist < bestDist) {
                bestDist = dist
                closestId = city.id
            }
        }
        return closestId
    }

    companion object {
        const val CHINA_WEST = 73.5
        const val CHINA_EAST = 135.0
        const val CHINA_SOUTH = 18.0
        const val CHINA_NORTH = 53.5
        private const val MIN_SPAN_LNG = 6.5
        private const val MIN_SPAN_LAT = 4.5
        private const val MARGIN_RATIO = 0.08

        fun create(
            widthPx: Float,
            heightPx: Float,
            paddingPx: Float,
            cities: List<CityBoundary>,
            weights: Map<String, Int>,
            trips: List<TripDTO>,
            placeCoordinates: List<LatLng>,
            fitToVisited: Boolean,
        ): FootprintProjection {
            val litCities = cities.filter { weights[it.id] != null }
            var w = CHINA_WEST
            var e = CHINA_EAST
            var s = CHINA_SOUTH
            var n = CHINA_NORTH

            if (fitToVisited && (litCities.isNotEmpty() || placeCoordinates.isNotEmpty() || trips.isNotEmpty())) {
                var minLng = Double.POSITIVE_INFINITY
                var maxLng = Double.NEGATIVE_INFINITY
                var minLat = Double.POSITIVE_INFINITY
                var maxLat = Double.NEGATIVE_INFINITY

                for (city in litCities) {
                    minLng = min(minLng, city.west)
                    maxLng = max(maxLng, city.east)
                    minLat = min(minLat, city.south)
                    maxLat = max(maxLat, city.north)
                }
                for (coord in placeCoordinates) {
                    minLng = min(minLng, coord.longitude)
                    maxLng = max(maxLng, coord.longitude)
                    minLat = min(minLat, coord.latitude)
                    maxLat = max(maxLat, coord.latitude)
                }
                for (trip in trips) {
                    for (seg in trip.segments) {
                        for (coord in GeoMath.coordinates(seg)) {
                            minLng = min(minLng, coord.longitude)
                            maxLng = max(maxLng, coord.longitude)
                            minLat = min(minLat, coord.latitude)
                            maxLat = max(maxLat, coord.latitude)
                        }
                    }
                }

                if (minLng.isFinite() && maxLng.isFinite() && minLat.isFinite() && maxLat.isFinite()) {
                    val rawSpanLng = maxLng - minLng
                    val rawSpanLat = maxLat - minLat
                    if (rawSpanLng < MIN_SPAN_LNG) {
                        val pad = (MIN_SPAN_LNG - rawSpanLng) / 2.0
                        minLng -= pad
                        maxLng += pad
                    }
                    if (rawSpanLat < MIN_SPAN_LAT) {
                        val pad = (MIN_SPAN_LAT - rawSpanLat) / 2.0
                        minLat -= pad
                        maxLat += pad
                    }
                    val marginLng = (maxLng - minLng) * MARGIN_RATIO
                    val marginLat = (maxLat - minLat) * MARGIN_RATIO
                    w = minLng - marginLng
                    e = maxLng + marginLng
                    s = minLat - marginLat
                    n = maxLat + marginLat
                }
            } else if (litCities.isNotEmpty()) {
                w = min(w, litCities.minOf { it.west })
                e = max(e, litCities.maxOf { it.east })
                s = min(s, litCities.minOf { it.south })
                n = max(n, litCities.maxOf { it.north })
            }

            val midLatRad = ((s + n) / 2.0) * PI / 180.0
            val squeeze = max(0.3, cos(midLatRad))
            val spanX = max((e - w) * squeeze, 1.0)
            val spanY = max(n - s, 1.0)
            val usableW = max(1.0, widthPx.toDouble() - paddingPx.toDouble() * 2.0)
            val usableH = max(1.0, heightPx.toDouble() - paddingPx.toDouble() * 2.0)
            val scale = min(usableW / spanX, usableH / spanY)
            val ox = (widthPx.toDouble() - spanX * scale) / 2.0
            val oy = (heightPx.toDouble() - spanY * scale) / 2.0

            return FootprintProjection(
                west = w,
                east = e,
                south = s,
                north = n,
                squeeze = squeeze,
                scale = scale,
                ox = ox,
                oy = oy,
            )
        }

        private fun ringContains(ring: List<Pair<Double, Double>>, x: Double, y: Double): Boolean {
            if (ring.size < 3) return false
            var inside = false
            var j = ring.size - 1
            for (i in ring.indices) {
                val (x1, y1) = ring[i]
                val (x2, y2) = ring[j]
                if ((y1 > y) != (y2 > y) && x < (x2 - x1) * (y - y1) / (y2 - y1) + x1) {
                    inside = !inside
                }
                j = i
            }
            return inside
        }
    }
}
