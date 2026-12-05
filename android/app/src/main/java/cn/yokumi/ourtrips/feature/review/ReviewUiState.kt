package cn.yokumi.ourtrips.feature.review

import cn.yokumi.ourtrips.core.geo.FogOfWarResult
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.SpaceMemberDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.spending.SpendingTotal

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
    val dishItems: List<String>,
    val fallbackPlaceName: String?,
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
    val yearSpanLabel: String?,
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
    val isEmpty: Boolean,
    val filteredTrips: List<TripDTO>,
    val collageMedia: List<MediaDTO>,
    val visitedCoordinates: List<LatLng>,
    val fogResult: FogOfWarResult,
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
}

/** 连续记录区间计算结果。 */
data class StreakResult(val startKey: String, val length: Int)
