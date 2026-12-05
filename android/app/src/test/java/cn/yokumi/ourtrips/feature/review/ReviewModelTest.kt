package cn.yokumi.ourtrips.feature.review

import cn.yokumi.ourtrips.core.geo.CityRegionParser
import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.BillKind
import cn.yokumi.ourtrips.core.model.CostInfo
import cn.yokumi.ourtrips.core.model.CostKind
import cn.yokumi.ourtrips.core.model.CostVerdict
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.core.model.RouteSegment
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceMemberDTO
import cn.yokumi.ourtrips.core.model.SpaceRole
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.SpaceType
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 回顾统计推导引擎单元测试：覆盖人生/单年过滤、多币种独立聚合、连续天数、高光去重、菜单分类、路线剪影与成员贡献。 */
class ReviewModelTest {

    private val sampleCitiesJson = """
        {"type":"FeatureCollection","features":[
            {"type":"Feature",
             "properties":{"id":"330100","name":"杭州市","cx":120.15,"cy":30.28},
             "geometry":{"type":"Polygon","coordinates":[[
                 [119.8,30.5],[120.6,30.5],[120.6,29.9],[119.8,29.9],[119.8,30.5]
             ]]}},
            {"type":"Feature",
             "properties":{"id":"320500","name":"苏州市","cx":120.62,"cy":31.30},
             "geometry":{"type":"Polygon","coordinates":[[
                 [120.2,31.6],[121.0,31.6],[121.0,31.0],[120.2,31.0],[120.2,31.6]
             ]]}}
        ]}
    """.trimIndent()

    private fun space(type: SpaceType = SpaceType.PERSONAL) = SpaceDTO(
        id = "spc_1",
        slug = "demo",
        name = "旅行志",
        type = type,
        description = "",
        role = SpaceRole.OWNER,
        memberCount = if (type == SpaceType.ORGANIZATION) 2 else 1,
        hasMapboxToken = false,
        createdAt = "2024-01-01T00:00:00Z",
    )

    private fun place(id: String, name: String, city: String, lat: Double, lng: Double) = PlaceDTO(
        id = id,
        spaceId = "spc_1",
        name = name,
        latitude = lat,
        longitude = lng,
        kind = "city",
        province = "",
        city = city,
        district = "",
        note = "",
        createdBy = "u1",
        updatedAt = "2026-01-01T00:00:00Z",
    )

    private fun media(id: String) = MediaDTO(
        id = id,
        url = "/media/$id.jpg",
        thumbUrl = "/media/$id-thumb.jpg",
        mimeType = "image/jpeg",
        sortOrder = 0,
    )

    private fun moment(
        id: String,
        dateKey: String,
        occurredAt: String = "${dateKey}T10:00:00Z",
        authorId: String = "u1",
        placeId: String? = null,
        tripId: String? = null,
        text: String = "",
        cost: CostInfo? = null,
        media: List<MediaDTO> = emptyList(),
    ) = MomentDTO(
        id = id,
        spaceId = "spc_1",
        tripId = tripId,
        placeId = placeId,
        authorId = authorId,
        authorName = authorId,
        authorAvatarColor = "#3b82f6",
        kind = MomentKind.MOMENT,
        occurredAt = occurredAt,
        dateKey = dateKey,
        text = text,
        cost = cost,
        media = media,
        createdAt = occurredAt,
        updatedAt = occurredAt,
    )

    private fun bill(
        id: String,
        dateKey: String,
        amount: Double,
        currency: String,
        authorId: String = "u1",
        kind: BillKind = BillKind.EXPENSE,
    ) = BillDTO(
        id = id,
        spaceId = "spc_1",
        authorId = authorId,
        authorName = authorId,
        authorAvatarColor = "#3b82f6",
        occurredAt = "${dateKey}T12:00:00Z",
        dateKey = dateKey,
        kind = kind,
        amount = amount,
        currency = currency,
        category = "餐饮",
        note = "",
    )

    private fun trip(
        id: String,
        startDate: String,
        endDate: String,
        dayCount: Int = 3,
        drivingKm: Double = 0.0,
        totalKm: Double = 0.0,
        placeIds: List<String> = emptyList(),
        momentIds: List<String> = emptyList(),
        segments: List<RouteSegment> = emptyList(),
    ) = TripDTO(
        id = id,
        spaceId = "spc_1",
        slug = id,
        title = "旅程 $id",
        startDate = startDate,
        endDate = endDate,
        description = "",
        straightLegs = emptyList(),
        waypoints = emptyList(),
        createdBy = "u1",
        dayCount = dayCount,
        placeIds = placeIds,
        momentIds = momentIds,
        photoCount = 0,
        drivingKm = drivingKm,
        totalKm = totalKm,
        segments = segments,
    )

    @Test
    fun `life vs single year filters moments trips bills and keeps multi-currency separate`() {
        val cities = CityRegionParser.parse(sampleCitiesJson)
        val hz = place("p_hz", "西湖", "杭州市", lat = 30.28, lng = 120.15)
        val sz = place("p_sz", "平江路", "苏州市", lat = 31.30, lng = 120.62)
        val snapshot = SpaceSnapshotDTO(
            space = space(),
            effectiveMapboxToken = "",
            members = emptyList(),
            places = listOf(hz, sz),
            trips = listOf(
                trip("t25", "2025-05-01", "2025-05-03", dayCount = 3, drivingKm = 180.4, totalKm = 200.0),
                trip("t26", "2026-04-01", "2026-04-05", dayCount = 5, drivingKm = 0.0, totalKm = 1250.6),
            ),
            moments = listOf(
                moment(
                    id = "m25",
                    dateKey = "2025-05-01",
                    placeId = "p_hz",
                    cost = CostInfo(kind = CostKind.FOOD, amount = 100.0, currency = "RMB"),
                    media = listOf(media("img1")),
                ),
                moment(
                    id = "m26",
                    dateKey = "2026-04-02",
                    placeId = "p_sz",
                    cost = CostInfo(kind = CostKind.FOOD, amount = 4500.0, currency = "JPY"),
                    media = listOf(media("img2"), media("img3")),
                ),
            ),
            bills = listOf(
                bill("b_cny", "2026-04-02", 250.0, "CNY"),
                bill("b_usd", "2026-04-03", 40.0, "USD"),
                bill("b_zero", "2026-04-03", 0.002, "EUR"),
            ),
        )
        val indexes = SnapshotIndexes(snapshot)

        val life = ReviewModel.compute(snapshot, indexes, cities, requestedYear = null)
        assertTrue(life.isLife)
        assertTrue(life.heroStats.contains(ReviewHeroStat.Moments(2)))
        assertEquals(2, life.filteredTrips.size)
        assertTrue(life.heroStats.contains(ReviewHeroStat.Cities(2)))
        assertEquals(2, life.lifeYearRows.size)
        assertEquals(2026, life.lifeYearRows[0].year)
        assertEquals(2025, life.lifeYearRows[1].year)
        // 多币种各自独立统计，且过滤 <= 0.004 的零碎余额。
        assertTrue(life.heroStats.contains(ReviewHeroStat.DrivingKm(180)))
        assertTrue(life.heroStats.contains(ReviewHeroStat.CnySpending(350)))
        assertEquals(
            listOf("JPY", "USD"),
            life.heroStats.filterIsInstance<ReviewHeroStat.ForeignSpending>().map { it.currency },
        )

        val year2026 = ReviewModel.compute(snapshot, indexes, cities, requestedYear = 2026)
        assertFalse(year2026.isLife)
        assertEquals(2026, year2026.selectedYear)
        assertTrue(year2026.heroStats.contains(ReviewHeroStat.Moments(1)))
        assertEquals(1, year2026.filteredTrips.size)
        assertTrue(year2026.heroStats.contains(ReviewHeroStat.TripKm(1251)))
        assertTrue(year2026.heroStats.contains(ReviewHeroStat.CnySpending(250)))
        assertTrue(year2026.lifeYearRows.isEmpty())
    }

    @Test
    fun `city deduplication strips administrative suffixes consistently across hero and life rows`() {
        val p1 = place("p1", "西湖", "杭州市", lat = 30.28, lng = 120.15)
        val p2 = place("p2", "灵隐寺", "杭州", lat = 30.24, lng = 120.10)
        val p3 = place("p3", "拙政园", "苏州市", lat = 31.32, lng = 120.63)
        val snapshot = SpaceSnapshotDTO(
            space = space(),
            effectiveMapboxToken = "",
            members = emptyList(),
            places = listOf(p1, p2, p3),
            trips = emptyList(),
            moments = listOf(
                moment("m1", "2026-04-01", placeId = "p1", text = "   "),
                moment("m2", "2026-04-02", placeId = "p2", text = "喝茶"),
                moment("m3", "2026-04-03", placeId = "p3", text = "园林"),
            ),
            bills = emptyList(),
        )
        val indexes = SnapshotIndexes(snapshot)

        val life = ReviewModel.compute(snapshot, indexes, cities = emptyList(), requestedYear = null)
        // 无内置城市多边形回退时，「杭州市」与「杭州」统一去重为 1 座城市，共 2 座。
        assertTrue(life.heroStats.contains(ReviewHeroStat.Cities(2)))
        assertEquals(2, life.lifeYearRows.single().cities)

        // 纯空白文本回退到地点名称，不显示空白标题。
        val year2026 = ReviewModel.compute(snapshot, indexes, cities = emptyList(), requestedYear = 2026)
        assertEquals("西湖", year2026.highlightItems.first { it.id == "first" }.textTitle)
    }

    @Test
    fun `longest streak spans month boundary and leap day accurately`() {
        val leapStreak = ReviewModel.computeLongestStreak(
            listOf("2024-01-01", "2024-02-28", "2024-02-29", "2024-03-01", "2024-03-05"),
        )
        assertEquals(StreakResult(startKey = "2024-02-28", length = 3), leapStreak)

        val nonLeapStreak = ReviewModel.computeLongestStreak(
            listOf("2025-02-27", "2025-02-28", "2025-03-01", "2025-03-02"),
        )
        assertEquals(StreakResult(startKey = "2025-02-27", length = 4), nonLeapStreak)
    }

    @Test
    fun `highlights omit last when single moment and prefer later date on busiest tie`() {
        val singleMoment = moment("m1", "2026-05-01", text = "出发日")
        val singleHighlights = ReviewModel.buildHighlights(listOf(singleMoment), emptyMap())
        assertEquals(listOf("first"), singleHighlights.map { it.id })

        val multiMoments = listOf(
            moment("m1", "2026-05-01", "2026-05-01T08:00:00Z", text = "第一条", media = listOf(media("a"))),
            moment("m2", "2026-05-01", "2026-05-01T14:00:00Z", text = "同日第二条", media = listOf(media("b"))),
            moment("m3", "2026-05-02", "2026-05-02T09:00:00Z", text = "次日", media = listOf(media("c"))),
            moment("m4", "2026-05-03", "2026-05-03T10:00:00Z", text = "第三天早", media = listOf(media("d"))),
            moment("m5", "2026-05-03", "2026-05-03T18:00:00Z", text = "最后一条", media = listOf(media("e"))),
        )
        val highlights = ReviewModel.buildHighlights(multiMoments, emptyMap())
        assertEquals(listOf("first", "busiest", "streak", "last"), highlights.map { it.id })
        // 5-01 和 5-03 同为 2 条，取较晚日期 2026-05-03。
        val busiest = highlights.first { it.id == "busiest" }
        assertEquals("2026-05-03", busiest.dateKey)
        assertEquals(ReviewHighlightLayout.GRID, busiest.layout)
        val streak = highlights.first { it.id == "streak" }
        assertEquals(3, streak.count)
        assertEquals(ReviewHighlightLayout.STRIPS, streak.layout)
        assertEquals(3, streak.photos.size)
    }

    @Test
    fun `food menu groups courses computes per-person price and strips city suffix`() {
        val places = mapOf(
            "p_hz" to place("p_hz", "知味观", "杭州市", 30.28, 120.15),
            "p_sz" to place("p_sz", "姑苏面馆", "苏州市", 31.30, 120.62),
        )
        val moments = listOf(
            moment(
                id = "f_good",
                dateKey = "2026-05-01",
                placeId = "p_hz",
                cost = CostInfo(
                    kind = CostKind.FOOD,
                    items = listOf("东坡肉", "片儿川"),
                    verdict = CostVerdict.GOOD,
                    amount = 200.0,
                    currency = "CNY",
                    people = 4,
                ),
            ),
            moment(
                id = "f_daily",
                dateKey = "2026-05-02",
                placeId = "p_hz",
                cost = CostInfo(
                    kind = CostKind.FOOD,
                    items = listOf("杭州小笼包"),
                    verdict = null,
                    amount = 36.0,
                    currency = "CNY",
                    people = 1,
                ),
            ),
            moment(
                id = "f_bad",
                dateKey = "2026-05-03",
                placeId = "p_sz",
                cost = CostInfo(
                    kind = CostKind.GENERAL,
                    items = emptyList(),
                    verdict = CostVerdict.BAD,
                    amount = 88.0,
                    currency = "CNY",
                    people = 2,
                ),
            ),
            moment(
                id = "non_food",
                dateKey = "2026-05-03",
                placeId = "p_sz",
                cost = CostInfo(kind = CostKind.GENERAL, verdict = null, amount = 50.0),
            ),
        )

        val menu = ReviewModel.buildFoodMenu(
            moments = moments,
            placesById = places,
            isLife = true,
            selectedYear = null,
            availableYears = listOf(2026, 2024),
        )
        assertEquals("2024–2026", menu.yearSpanLabel)
        assertEquals(3, menu.total)
        assertEquals(2, menu.citiesCount)
        assertEquals(
            listOf(ReviewFoodCourseKind.SIGNATURE, ReviewFoodCourseKind.DAILY, ReviewFoodCourseKind.AVOID),
            menu.courses.map { it.kind },
        )

        val signatureDish = menu.courses[0].items.single()
        assertEquals(listOf("东坡肉", "片儿川"), signatureDish.dishItems)
        assertEquals("东坡肉、片儿川", signatureDish.formattedTitle(Locale.CHINA))
        assertEquals("东坡肉, 片儿川", signatureDish.formattedTitle(Locale.US))
        assertEquals("杭州", signatureDish.displayCity)
        assertEquals(50.0, signatureDish.perPersonAmount ?: 0.0, 1e-6)
        assertEquals(4, signatureDish.peopleCount)

        // 标题「杭州小笼包」已包含城市名「杭州」，自动省略右侧城市标签。
        val dailyDish = menu.courses[1].items.single()
        assertEquals("", dailyDish.displayCity)

        // 菜品列表为空时回退地点名，且避雷组标记 isAvoid = true。
        assertTrue(menu.courses[2].isAvoid)
        val avoidDish = menu.courses[2].items.single()
        assertEquals("姑苏面馆", avoidDish.formattedTitle(Locale.CHINA))
        assertEquals("姑苏面馆", avoidDish.formattedTitle(Locale.US))
        assertEquals("苏州", avoidDish.displayCity)
        assertEquals(44.0, avoidDish.perPersonAmount ?: 0.0, 1e-6)
    }

    @Test
    fun `route glyph strips outer plane legs when ground legs exist and falls back to places`() {
        val segPlaneOut = RouteSegment(
            fromPlaceId = "a",
            toPlaceId = "b",
            mode = RouteMode.PLANE,
            straight = true,
            coordinates = listOf(listOf(116.4, 39.9), listOf(120.15, 30.28)),
            distanceKm = 1100.0,
            durationSec = 7200.0,
        )
        val segCar = RouteSegment(
            fromPlaceId = "b",
            toPlaceId = "c",
            mode = RouteMode.CAR,
            straight = false,
            coordinates = listOf(listOf(120.15, 30.28), listOf(120.62, 31.30)),
            distanceKm = 150.0,
            durationSec = 7200.0,
        )
        val segPlaneBack = RouteSegment(
            fromPlaceId = "c",
            toPlaceId = "a",
            mode = RouteMode.PLANE,
            straight = true,
            coordinates = listOf(listOf(120.62, 31.30), listOf(116.4, 39.9)),
            distanceKm = 1050.0,
            durationSec = 7000.0,
        )

        val mixedTrip = trip("t1", "2026-05-01", "2026-05-04", segments = listOf(segPlaneOut, segCar, segPlaneBack))
        val mixedLines = ReviewModel.buildRouteGlyphLines(mixedTrip, emptyMap())
        assertEquals(1, mixedLines.size)
        assertEquals(30.28, mixedLines[0][0].latitude, 1e-6)
        assertEquals(31.30, mixedLines[0][1].latitude, 1e-6)

        // 纯航班旅程保留航段不返回空。
        val planeOnlyTrip = trip("t2", "2026-05-01", "2026-05-02", segments = listOf(segPlaneOut))
        assertEquals(1, ReviewModel.buildRouteGlyphLines(planeOnlyTrip, emptyMap()).size)

        // 无 segments 时回退 trip.placeIds。
        val places = mapOf(
            "p1" to place("p1", "A", "杭州市", 30.2, 120.1),
            "p2" to place("p2", "B", "苏州市", 31.3, 120.6),
        )
        val fallbackTrip = trip("t3", "2026-05-01", "2026-05-02", placeIds = listOf("p1", "p2"))
        val fallbackLines = ReviewModel.buildRouteGlyphLines(fallbackTrip, places)
        assertEquals(1, fallbackLines.size)
        assertEquals(2, fallbackLines[0].size)
    }

    @Test
    fun `organization contributions sort by moments descending with minimum bar share`() {
        val members = listOf(
            SpaceMemberDTO("u1", "小张", "z@example.com", "#3b82f6", SpaceRole.OWNER, "2026-01-01"),
            SpaceMemberDTO("u2", "小李", "l@example.com", "#10b981", SpaceRole.MEMBER, "2026-01-01"),
            SpaceMemberDTO("u3", "小王", "w@example.com", "#f59e0b", SpaceRole.MEMBER, "2026-01-01"),
        )
        val snapshot = SpaceSnapshotDTO(
            space = space(SpaceType.ORGANIZATION),
            effectiveMapboxToken = "",
            members = members,
            places = emptyList(),
            trips = emptyList(),
            moments = listOf(
                moment("m1", "2026-05-01", authorId = "u2", media = listOf(media("p1"), media("p2"))),
                moment("m2", "2026-05-02", authorId = "u2"),
                moment("m3", "2026-05-03", authorId = "u1"),
            ),
            bills = listOf(
                bill("b1", "2026-05-01", 300.0, "CNY", authorId = "u2"),
                bill("b2", "2026-05-01", 2000.0, "JPY", authorId = "u2"),
            ),
        )
        val state = ReviewModel.compute(snapshot, SnapshotIndexes(snapshot), emptyList(), requestedYear = null)
        assertEquals(listOf("u2", "u1", "u3"), state.memberContributions.map { it.member.userId })
        assertEquals(1.0f, state.memberContributions[0].share, 1e-5f)
        assertEquals(2, state.memberContributions[0].photos)
        assertEquals(listOf("CNY", "JPY"), state.memberContributions[0].spendingTotals.map { it.currency })
        assertEquals(0.5f, state.memberContributions[1].share, 1e-5f)
        assertEquals(0.06f, state.memberContributions[2].share, 1e-5f)
    }
}
