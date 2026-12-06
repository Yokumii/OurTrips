package cn.yokumi.ourtrips.feature.review

import android.content.res.Resources
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaLoader
import cn.yokumi.ourtrips.core.media.AvatarMediaLoader
import cn.yokumi.ourtrips.core.text.CurrencyText
import cn.yokumi.ourtrips.core.text.DateText
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** 预加载完成的回顾长图导出位图资源（缩略图与成员头像）。 */
data class ReviewExportAssets(
    val thumbnails: Map<String, Bitmap> = emptyMap(),
    val avatars: Map<String, Bitmap> = emptyMap(),
)

/** 回顾长图导出的全部本地化文案集合，便于纯 Kotlin 测试与中英双语渲染。 */
data class ReviewLongImageLabels(
    val isChinese: Boolean,
    val lifeTitle: String,
    val subtitlePersonal: String,
    val subtitleOrg: (Int) -> String,
    val subtitleFormat: (String, String) -> String,
    val statMoments: String,
    val statPhotos: String,
    val statDays: String,
    val statCities: String,
    val statDrivingKm: String,
    val statTripKm: String,
    val statCnySpending: String,
    val statForeignSpending: (String) -> String,
    val sectionEveryYear: String,
    val unitYears: String,
    val lifeYearSummary: (Int, Int, Int) -> String,
    val lifeYearTripsSuffix: (Int) -> String,
    val sectionEveryDay: String,
    val mosaicDetail: (Int) -> String,
    val mosaicMonthLabel: (Int) -> String,
    val mosaicLegendPhoto: String,
    val mosaicLegendWords: String,
    val mosaicLegendTrip: String,
    val sectionHighlights: String,
    val highlightFirst: String,
    val highlightBusiest: String,
    val highlightStreak: String,
    val highlightLast: String,
    val highlightFallbackPhoto: String,
    val highlightBusiestTitle: (Int) -> String,
    val highlightStreakTitle: (Int) -> String,
    val highlightStreakDate: (String) -> String,
    val sectionFootprint: String,
    val unitProvinces: String,
    val unitCities: String,
    val footprintCityCount: (Int) -> String,
    val sectionTrips: String,
    val unitTripTimes: String,
    val unitDaysOnRoad: String,
    val tripMetaDays: (Int) -> String,
    val tripMetaDaysKm: (Int, String) -> String,
    val menuTitleLife: String,
    val menuTitleYear: String,
    val menuDishes: (Int) -> String,
    val menuDishesCities: (Int, Int) -> String,
    val menuCourseSignature: String,
    val menuCourseDaily: String,
    val menuCourseAvoid: String,
    val foodDefaultTitle: String,
    val foodPerPerson: (String) -> String,
    val sectionContributions: String,
    val contributionsMembers: (Int) -> String,
    val contributionsRowMeta: (Int, Int) -> String,
    val footerLife: String,
    val footerYear: (Int) -> String,
) {
    companion object {
        fun fromResources(resources: Resources): ReviewLongImageLabels {
            val locale = resources.configuration.locales[0] ?: Locale.getDefault()
            val isChinese = locale.language.startsWith("zh", ignoreCase = true)
            return ReviewLongImageLabels(
                isChinese = isChinese,
                lifeTitle = resources.getString(R.string.review_year_life),
                subtitlePersonal = resources.getString(R.string.review_subtitle_personal),
                subtitleOrg = { n -> resources.getString(R.string.review_subtitle_org, n) },
                subtitleFormat = { name, suffix -> resources.getString(R.string.review_subtitle_format, name, suffix) },
                statMoments = resources.getString(R.string.review_stat_moments),
                statPhotos = resources.getString(R.string.review_stat_photos),
                statDays = resources.getString(R.string.review_stat_days),
                statCities = resources.getString(R.string.review_stat_cities),
                statDrivingKm = resources.getString(R.string.review_stat_driving_km),
                statTripKm = resources.getString(R.string.review_stat_trip_km),
                statCnySpending = resources.getString(R.string.review_stat_cny_spending),
                statForeignSpending = { c -> resources.getString(R.string.review_stat_foreign_spending, c) },
                sectionEveryYear = resources.getString(R.string.review_section_every_year),
                unitYears = resources.getString(R.string.review_unit_years),
                lifeYearSummary = { m, d, c -> resources.getString(R.string.review_life_year_summary, m, d, c) },
                lifeYearTripsSuffix = { t -> resources.getString(R.string.review_life_year_trips_suffix, t) },
                sectionEveryDay = resources.getString(R.string.review_section_every_day),
                mosaicDetail = { d -> resources.getString(R.string.review_mosaic_detail, d) },
                mosaicMonthLabel = { m -> DateText.formatMonthCompact(m, locale) },
                mosaicLegendPhoto = resources.getString(R.string.review_mosaic_legend_photo),
                mosaicLegendWords = resources.getString(R.string.review_mosaic_legend_words),
                mosaicLegendTrip = resources.getString(R.string.review_mosaic_legend_trip),
                sectionHighlights = resources.getString(R.string.review_section_highlights),
                highlightFirst = resources.getString(R.string.review_highlight_first),
                highlightBusiest = resources.getString(R.string.review_highlight_busiest),
                highlightStreak = resources.getString(R.string.review_highlight_streak),
                highlightLast = resources.getString(R.string.review_highlight_last),
                highlightFallbackPhoto = resources.getString(R.string.review_highlight_fallback_photo),
                highlightBusiestTitle = { n -> resources.getString(R.string.review_highlight_busiest_title, n) },
                highlightStreakTitle = { n -> resources.getString(R.string.review_highlight_streak_title, n) },
                highlightStreakDate = { d -> resources.getString(R.string.review_highlight_streak_date, d) },
                sectionFootprint = resources.getString(R.string.review_section_footprint),
                unitProvinces = resources.getString(R.string.review_unit_provinces),
                unitCities = resources.getString(R.string.review_unit_cities),
                footprintCityCount = { n -> resources.getString(R.string.review_footprint_city_count, n) },
                sectionTrips = resources.getString(R.string.review_section_trips),
                unitTripTimes = resources.getString(R.string.review_unit_trip_times),
                unitDaysOnRoad = resources.getString(R.string.review_unit_days_on_road),
                tripMetaDays = { d -> resources.getString(R.string.review_trip_meta_days, d) },
                tripMetaDaysKm = { d, km -> resources.getString(R.string.review_trip_meta_days_km, d, km) },
                menuTitleLife = resources.getString(R.string.review_menu_title_life),
                menuTitleYear = resources.getString(R.string.review_menu_title_year),
                menuDishes = { n -> resources.getString(R.string.review_menu_dishes, n) },
                menuDishesCities = { d, c -> resources.getString(R.string.review_menu_dishes_cities, d, c) },
                menuCourseSignature = resources.getString(R.string.review_menu_course_signature),
                menuCourseDaily = resources.getString(R.string.review_menu_course_daily),
                menuCourseAvoid = resources.getString(R.string.review_menu_course_avoid),
                foodDefaultTitle = resources.getString(R.string.review_food_default_title),
                foodPerPerson = { p -> resources.getString(R.string.review_food_per_person, p) },
                sectionContributions = resources.getString(R.string.review_section_contributions),
                contributionsMembers = { n -> resources.getString(R.string.review_contributions_members, n) },
                contributionsRowMeta = { m, p -> resources.getString(R.string.review_contributions_row_meta, m, p) },
                footerLife = resources.getString(R.string.review_export_footer_life),
                footerYear = { yr -> resources.getString(R.string.review_export_footer_year, yr) },
            )
        }
    }
}

/** 收集长图导出所需的全部去重图片路径（小拼贴与菜品用缩略图，高光与宽幅旅程封面用主图以防二次裁切发糊）。 */
internal fun collectExportThumbPaths(state: ReviewUiState): List<String> = buildList {
    for (media in state.collageMedia.take(12)) {
        add(media.thumbUrl)
    }
    if (!state.isLife) {
        for (item in state.highlightItems) {
            for (photo in item.photos) {
                add(photo.url)
            }
        }
    }
    for (card in state.tripCards) {
        card.cover?.url?.let(::add)
    }
    for (course in state.foodMenu.courses) {
        for (dish in course.items) {
            dish.thumb?.thumbUrl?.let(::add)
        }
    }
}.distinct()

/** 收集组织空间贡献榜所需的成员邮箱（用于并行预加载 QQ 头像）。 */
internal fun collectExportAvatarEmails(state: ReviewUiState): List<String> = if (state.isOrganization) {
    state.memberContributions.mapNotNull { it.member.email.takeIf(String::isNotBlank) }.distinct()
} else {
    emptyList()
}

/** 并行预加载长图所需的全部鉴权缩略图与成员头像，失败项静默跳过由渲染器回退兜底。 */
internal suspend fun preloadReviewExportAssets(
    state: ReviewUiState,
    mediaLoader: AuthenticatedMediaLoader,
    avatarLoader: AvatarMediaLoader,
    density: Float,
): ReviewExportAssets = coroutineScope {
    val thumbPaths = collectExportThumbPaths(state)
    val emails = collectExportAvatarEmails(state)

    val thumbDeferreds = thumbPaths.map { path ->
        async {
            val bitmap = runCatching {
                mediaLoader.loadBitmap(path = path, density = density, maxDimensionPx = 1280)?.asAndroidBitmap()
            }.getOrNull()
            path to bitmap
        }
    }
    val avatarDeferreds = emails.map { email ->
        async {
            val bitmap = runCatching {
                avatarLoader.load(email = email)?.asAndroidBitmap()
            }.getOrNull()
            email to bitmap
        }
    }

    val thumbnails = buildMap {
        for ((path, bitmap) in thumbDeferreds.awaitAll()) {
            if (bitmap != null) put(path, bitmap)
        }
    }
    val avatars = buildMap {
        for ((email, bitmap) in avatarDeferreds.awaitAll()) {
            if (bitmap != null) put(email, bitmap)
        }
    }
    ReviewExportAssets(thumbnails = thumbnails, avatars = avatars)
}

/** 将统计项格式化为「数值 + 单位说明」文本对。 */
internal fun formatExportStat(
    stat: ReviewHeroStat,
    labels: ReviewLongImageLabels,
    numberFormat: NumberFormat,
): Pair<String, String> = when (stat) {
    is ReviewHeroStat.Moments -> numberFormat.format(stat.count) to labels.statMoments

    is ReviewHeroStat.Photos -> numberFormat.format(stat.count) to labels.statPhotos

    is ReviewHeroStat.ActiveDays -> numberFormat.format(stat.count) to labels.statDays

    is ReviewHeroStat.Cities -> numberFormat.format(stat.count) to labels.statCities

    is ReviewHeroStat.DrivingKm -> numberFormat.format(stat.km) to labels.statDrivingKm

    is ReviewHeroStat.TripKm -> numberFormat.format(stat.km) to labels.statTripKm

    is ReviewHeroStat.CnySpending -> numberFormat.format(stat.amountRounded) to labels.statCnySpending

    is ReviewHeroStat.ForeignSpending -> CurrencyText.formatCurrency(stat.total, stat.currency) to
        labels.statForeignSpending(stat.currency)
}

/** 构造回顾长图分享文件名后缀（如 `life` 或 `2025`）。 */
internal fun reviewExportFileTag(spaceSlug: String, selectedYear: Int?): String =
    "review_${spaceSlug}_${selectedYear?.toString() ?: "life"}"
