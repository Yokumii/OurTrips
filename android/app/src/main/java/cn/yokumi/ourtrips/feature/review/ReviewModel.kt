package cn.yokumi.ourtrips.feature.review

import cn.yokumi.ourtrips.core.geo.CityBoundary
import cn.yokumi.ourtrips.core.geo.FogOfWar
import cn.yokumi.ourtrips.core.geo.FogOfWarResult
import cn.yokumi.ourtrips.core.geo.GeoMath
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.CostInfo
import cn.yokumi.ourtrips.core.model.CostKind
import cn.yokumi.ourtrips.core.model.CostVerdict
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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * 回顾 Tab 纯统计与几何推导引擎，口径与 iOS `ReviewTabView.swift` 保持一致。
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
            distinctCityCount(filteredMoments, indexes.placesById)
        }

        val totalDays = filteredMoments.mapTo(HashSet()) { it.dateKey }.size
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
            isEmpty = filteredMoments.isEmpty() && filteredTrips.isEmpty(),
            filteredTrips = filteredTrips,
            collageMedia = allMedia.take(MAX_COLLAGE_MEDIA),
            visitedCoordinates = visitedCoordinates,
            fogResult = fogResult,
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

    /** 按规范化城市简称去重统计城市数（例如「杭州市」与「杭州」记为同一座城市）。 */
    private fun distinctCityCount(moments: List<MomentDTO>, placesById: Map<String, PlaceDTO>): Int {
        val uniqueCities = HashSet<String>()
        for (moment in moments) {
            val rawCity = moment.placeId?.let { placesById[it]?.city } ?: continue
            val normalized = RegionText.stripCitySuffix(rawCity)
            if (normalized.isNotEmpty()) uniqueCities.add(normalized)
        }
        return uniqueCities.size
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
    ): List<ReviewLifeYearRow> {
        if (availableYears.isEmpty()) return emptyList()
        val momentsByYear = snapshot.moments.groupBy { it.year }
        val tripsByYear = snapshot.trips.groupBy { it.startYear }
        return availableYears.map { year ->
            val ym = momentsByYear[year].orEmpty()
            val yt = tripsByYear[year].orEmpty()
            val days = ym.mapTo(HashSet()) { it.dateKey }.size
            val cities = distinctCityCount(ym, placesById)
            ReviewLifeYearRow(year = year, moments = ym.size, days = days, cities = cities, trips = yt.size)
        }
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

    private fun momentTitleOrPlace(moment: MomentDTO, placesById: Map<String, PlaceDTO>): String? =
        moment.text.trim().takeIf { it.isNotEmpty() }?.take(20)
            ?: moment.placeId?.let { placesById[it]?.name }?.trim()?.takeIf { it.isNotEmpty() }

    internal fun buildFoodMenu(
        moments: List<MomentDTO>,
        placesById: Map<String, PlaceDTO>,
        isLife: Boolean,
        selectedYear: Int?,
        availableYears: List<Int>,
    ): ReviewFoodMenuData {
        val foodEntries = moments.mapNotNull { moment ->
            val cost = moment.cost ?: return@mapNotNull null
            if (cost.kind == CostKind.FOOD || cost.verdict != null) moment to cost else null
        }
        val citiesCount = distinctCityCount(foodEntries.map { it.first }, placesById)

        fun toDish(moment: MomentDTO, cost: CostInfo): ReviewFoodDish {
            val place = moment.placeId?.let { placesById[it] }
            val dishItems = cost.items.mapNotNull { it.trim().takeIf(String::isNotEmpty) }
            val fallbackPlaceName = place?.name?.trim()?.takeIf(String::isNotEmpty)
            val rawCity = place?.city?.let(RegionText::stripCitySuffix).orEmpty()
            val titleMentionsCity = when {
                rawCity.isEmpty() -> false
                dishItems.isNotEmpty() -> dishItems.any { it.contains(rawCity) }
                else -> fallbackPlaceName?.contains(rawCity) == true
            }
            val displayCity = if (rawCity.isNotEmpty() && !titleMentionsCity) rawCity else ""
            val peopleCount = max(1, cost.people ?: 1)
            val perPersonAmount = cost.amount?.takeIf { it > 0.0 }?.let { it / peopleCount.toDouble() }
            return ReviewFoodDish(
                moment = moment,
                dishItems = dishItems,
                fallbackPlaceName = fallbackPlaceName,
                displayCity = displayCity,
                perPersonAmount = perPersonAmount,
                peopleCount = peopleCount,
                currency = cost.currency,
                thumb = moment.media.firstOrNull(),
            )
        }

        val signature = ArrayList<ReviewFoodDish>()
        val daily = ArrayList<ReviewFoodDish>()
        val avoid = ArrayList<ReviewFoodDish>()
        for ((moment, cost) in foodEntries) {
            val dish = toDish(moment, cost)
            when (cost.verdict) {
                CostVerdict.GOOD -> signature += dish
                CostVerdict.BAD -> avoid += dish
                CostVerdict.OK, null -> daily += dish
            }
        }

        val courses = listOf(
            ReviewFoodCourse(kind = ReviewFoodCourseKind.SIGNATURE, isAvoid = false, items = signature),
            ReviewFoodCourse(kind = ReviewFoodCourseKind.DAILY, isAvoid = false, items = daily),
            ReviewFoodCourse(kind = ReviewFoodCourseKind.AVOID, isAvoid = true, items = avoid),
        ).filter { it.items.isNotEmpty() }

        val yearSpanLabel = if (isLife) {
            val sorted = availableYears.sorted()
            val first = sorted.firstOrNull()
            val last = sorted.lastOrNull()
            if (first != null && last != null) {
                if (first == last) "$first" else "$first–$last"
            } else {
                null
            }
        } else {
            selectedYear?.toString()
        }

        return ReviewFoodMenuData(
            yearSpanLabel = yearSpanLabel,
            total = foodEntries.size,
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
        val momentsByAuthor = filteredMoments.groupBy { it.authorId }
        val billsByAuthor = filteredBills.groupBy { it.authorId }
        val raw = members.map { member ->
            val ms = momentsByAuthor[member.userId].orEmpty()
            val bs = billsByAuthor[member.userId].orEmpty()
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
