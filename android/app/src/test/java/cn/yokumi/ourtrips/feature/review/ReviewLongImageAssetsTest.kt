package cn.yokumi.ourtrips.feature.review

import cn.yokumi.ourtrips.core.geo.FogOfWarResult
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.SpaceMemberDTO
import cn.yokumi.ourtrips.core.model.SpaceRole
import cn.yokumi.ourtrips.core.model.TripDTO
import java.text.NumberFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class ReviewLongImageAssetsTest {

    @Test
    fun collectExportThumbPathsDeduplicatesAndSkipsHighlightsInLifeMode() {
        val m1 = media("m1")
        val m2 = media("m2")
        val m3 = media("m3")
        val m4 = media("m4")

        val baseState = sampleState(
            selectedYear = 2025,
            isOrganization = true,
            collageMedia = listOf(m1, m2),
            highlightPhotos = listOf(m2, m3),
            tripCover = m1,
            dishThumb = m4,
        )
        assertEquals(
            listOf("/t/m1", "/t/m2", "/u/m2", "/u/m3", "/u/m1", "/t/m4"),
            collectExportThumbPaths(baseState),
        )

        val lifeState = baseState.copy(selectedYear = null)
        assertEquals(
            listOf("/t/m1", "/t/m2", "/u/m1", "/t/m4"),
            collectExportThumbPaths(lifeState),
        )
    }

    @Test
    fun collectExportAvatarEmailsOnlyAppliesToOrganizationSpaces() {
        val orgState = sampleState(selectedYear = 2025, isOrganization = true)
        assertEquals(listOf("a@qq.com", "b@qq.com"), collectExportAvatarEmails(orgState))

        val personalState = orgState.copy(isOrganization = false)
        assertEquals(emptyList<String>(), collectExportAvatarEmails(personalState))
    }

    @Test
    fun reviewExportFileTagHandlesLifeAndYearModes() {
        assertEquals("review_org-demo_life", reviewExportFileTag("org-demo", null))
        assertEquals("review_org-demo_2025", reviewExportFileTag("org-demo", 2025))
    }

    @Test
    fun formatExportStatFormatsCnyAndForeignCurrenciesSeparately() {
        val labels = sampleLabels()
        val format = NumberFormat.getIntegerInstance(Locale.US)
        assertEquals("1,250" to "元累计花销", formatExportStat(ReviewHeroStat.CnySpending(1250), labels, format))
        assertEquals(
            "¥12,800" to "JPY 花销",
            formatExportStat(ReviewHeroStat.ForeignSpending("JPY", 12800.0), labels, format),
        )
    }

    private fun media(id: String) = MediaDTO(
        id = id,
        url = "/u/$id",
        thumbUrl = "/t/$id",
        mimeType = "image/jpeg",
        width = 800,
        height = 600,
        sortOrder = 0,
    )

    private fun sampleState(
        selectedYear: Int?,
        isOrganization: Boolean,
        collageMedia: List<MediaDTO> = emptyList(),
        highlightPhotos: List<MediaDTO> = emptyList(),
        tripCover: MediaDTO? = null,
        dishThumb: MediaDTO? = null,
    ): ReviewUiState {
        val moment = MomentDTO(
            id = "mom1",
            spaceId = "spc_1",
            authorId = "u1",
            authorName = "阿明",
            authorAvatarColor = "#3b82f6",
            kind = MomentKind.MOMENT,
            occurredAt = "2025-05-01T12:00:00+08:00",
            dateKey = "2025-05-01",
            text = "西湖醋鱼",
            media = emptyList(),
            createdAt = "2025-05-01T12:00:00Z",
            updatedAt = "2025-05-01T12:00:00Z",
        )
        val trip = TripDTO(
            id = "trp1",
            spaceId = "spc_1",
            slug = "hz",
            title = "杭州周末",
            startDate = "2025-05-01",
            endDate = "2025-05-02",
            description = "",
            straightLegs = emptyList(),
            waypoints = emptyList(),
            createdBy = "u1",
            dayCount = 2,
            placeIds = emptyList(),
            momentIds = listOf("mom1"),
            photoCount = 0,
            drivingKm = 0.0,
            totalKm = 0.0,
            segments = emptyList(),
        )
        return ReviewUiState(
            selectedYear = selectedYear,
            spaceName = "同行小队",
            isOrganization = isOrganization,
            memberCount = 2,
            availableYears = listOf(2025),
            isEmpty = false,
            filteredTrips = listOf(trip),
            collageMedia = collageMedia,
            visitedCoordinates = emptyList(),
            fogResult = FogOfWarResult(
                citiesCount = 0,
                provincesCount = 0,
                weights = emptyMap(),
                topCities = emptyList(),
            ),
            heroStats = emptyList(),
            lifeYearRows = emptyList(),
            yearMosaic = null,
            highlightItems = listOf(
                ReviewHighlightItem(
                    id = "first",
                    kind = ReviewHighlightKind.FIRST,
                    textTitle = "第一条",
                    count = 1,
                    layout = ReviewHighlightLayout.SINGLE,
                    photos = highlightPhotos,
                    dateKey = "2025-05-01",
                ),
            ),
            tripCards = listOf(
                ReviewTripCardData(
                    trip = trip,
                    cover = tripCover,
                    routeGlyphLines = emptyList(),
                    shortDateLabel = "05.01",
                ),
            ),
            totalTripDays = 2,
            foodMenu = ReviewFoodMenuData(
                yearSpanLabel = "2025",
                total = 1,
                citiesCount = 1,
                courses = listOf(
                    ReviewFoodCourse(
                        kind = ReviewFoodCourseKind.SIGNATURE,
                        isAvoid = false,
                        items = listOf(
                            ReviewFoodDish(
                                moment = moment,
                                dishItems = listOf("西湖醋鱼"),
                                fallbackPlaceName = "楼外楼",
                                displayCity = "杭州",
                                perPersonAmount = 98.0,
                                peopleCount = 2,
                                currency = "CNY",
                                thumb = dishThumb,
                            ),
                        ),
                    ),
                ),
            ),
            memberContributions = listOf(
                ReviewMemberContribution(
                    member = SpaceMemberDTO("u1", "阿明", "a@qq.com", "#3b82f6", SpaceRole.OWNER, "2025-01-01"),
                    moments = 4,
                    photos = 6,
                    spendingTotals = emptyList(),
                    share = 1f,
                ),
                ReviewMemberContribution(
                    member = SpaceMemberDTO("u2", "阿红", "b@qq.com", "#10b981", SpaceRole.MEMBER, "2025-01-01"),
                    moments = 2,
                    photos = 3,
                    spendingTotals = emptyList(),
                    share = 0.5f,
                ),
                ReviewMemberContribution(
                    member = SpaceMemberDTO("u3", "空白", "", "#f59e0b", SpaceRole.MEMBER, "2025-01-01"),
                    moments = 1,
                    photos = 0,
                    spendingTotals = emptyList(),
                    share = 0.25f,
                ),
            ),
        )
    }

    private fun sampleLabels() = ReviewLongImageLabels(
        isChinese = true,
        lifeTitle = "人生",
        subtitlePersonal = "个人旅行档案",
        subtitleOrg = { "$it 人共建" },
        subtitleFormat = { n, s -> "$n · $s" },
        statMoments = "个时刻",
        statPhotos = "张照片",
        statDays = "天有记录",
        statCities = "个城市",
        statDrivingKm = "公里自驾",
        statTripKm = "公里旅程",
        statCnySpending = "元累计花销",
        statForeignSpending = { "$it 花销" },
        sectionEveryYear = "每一年",
        unitYears = "年",
        lifeYearSummary = { m, d, c -> "$m 时刻 · $d 天 · $c 城" },
        lifeYearTripsSuffix = { " · $it 旅程" },
        sectionEveryDay = "每一天",
        mosaicDetail = { "$it 天有迹可循" },
        mosaicMonthLabel = { "${it}月" },
        mosaicLegendPhoto = "有照片",
        mosaicLegendWords = "有记录",
        mosaicLegendTrip = "旅程中",
        sectionHighlights = "高光时刻",
        highlightFirst = "第一条",
        highlightBusiest = "最满的一天",
        highlightStreak = "最长连续记录",
        highlightLast = "最近一条",
        highlightFallbackPhoto = "一张照片",
        highlightBusiestTitle = { "记了 $it 条" },
        highlightStreakTitle = { "连续 $it 天" },
        highlightStreakDate = { "${it}起" },
        sectionFootprint = "足迹版图",
        unitProvinces = "个省",
        unitCities = "座城市",
        footprintCityCount = { "$it 条" },
        sectionTrips = "旅程轨迹",
        unitTripTimes = "次",
        unitDaysOnRoad = "天在路上",
        tripMetaDays = { "$it 天" },
        tripMetaDaysKm = { d, km -> "$d 天 · $km km" },
        menuTitleLife = "人生菜单",
        menuTitleYear = "年度菜单",
        menuDishes = { "$it 道" },
        menuDishesCities = { d, c -> "$d 道 · $c 城" },
        menuCourseSignature = "招牌",
        menuCourseDaily = "家常",
        menuCourseAvoid = "避雷",
        foodDefaultTitle = "旅途美食",
        foodPerPerson = { "$it/人" },
        sectionContributions = "同行贡献",
        contributionsMembers = { "$it 位成员" },
        contributionsRowMeta = { m, p -> "$m 条记录 · $p 张照片" },
        footerLife = "OurTrips · 人生旅行档案",
        footerYear = { "OurTrips · $it 年度回顾" },
    )
}
