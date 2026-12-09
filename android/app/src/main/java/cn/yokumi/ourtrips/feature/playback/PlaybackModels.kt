package cn.yokumi.ourtrips.feature.playback

import cn.yokumi.ourtrips.core.data.preferences.PlaybackSettings
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.text.RegionText

/** 回放时间轴上的单个站点（对应旅程中按时间升序排列的一条时刻）。 */
data class PlaybackStop(
    val id: String,
    val stopIndex: Int,
    val moment: MomentDTO,
    val place: PlaceDTO?,
    val day: Int,
    val dateKey: String,
    val time: String?,
) {
    val images: List<MediaDTO>
        get() = moment.media

    /** 完整地名；若该时刻未关联地点则为 null，由界面层用多语言「旅途中」兜底。 */
    val placeName: String?
        get() = place?.name?.takeIf { it.isNotBlank() }

    /** 去除括号后缀的紧凑地名；若未关联地点则为 null。 */
    val shortPlaceName: String?
        get() = placeName?.let(RegionText::shortPlaceName)

    val coordinate: LatLng?
        get() = place?.let { LatLng(latitude = it.latitude, longitude = it.longitude) }
}

/** 相邻两站之间的行驶/飞行段。 */
data class PlaybackLeg(
    val fromStopIndex: Int,
    val toStopIndex: Int,
    val mode: RouteMode,
    val line: PlaybackMeasuredLine,
    val distanceKm: Double,
    val headingDegrees: Double,
) {
    val isZeroLength: Boolean
        get() = line.isZeroLength
}

/** 回放故事时间轴上的四类幻灯片（对齐 Web `slides.ts` 与 iOS `PlaybackSlide`）。 */
sealed interface PlaybackSlide {
    val id: String
    val isDayOpener: Boolean
        get() = this is Day

    data object Intro : PlaybackSlide {
        override val id: String = "intro"
    }

    data class Day(val day: Int, val dateKey: String, val placeNames: List<String>, val firstStopIndex: Int) :
        PlaybackSlide {
        override val id: String = "day-$day-$firstStopIndex"
    }

    data class Stop(val stopIndex: Int) : PlaybackSlide {
        override val id: String = "stop-$stopIndex"
    }

    data object Summary : PlaybackSlide {
        override val id: String = "summary"
    }
}

/** 回放实时滚动时钟（结构化字段，界面层按 Locale 格式化）。 */
data class PlaybackClock(val day: Int, val dateKey: String, val time: String?)

/** 旅程回顾页统计指标类型（文案由界面层按多语言资源解析）。 */
enum class PlaybackStatKind {
    DAYS,
    MOMENTS,
    PLACES,
    PHOTOS,
    DRIVING_KM,
    DRIVING_HOURS,
    TOTAL_KM,
}

/** 旅程回顾页单条指标项。 */
data class PlaybackSummaryStat(val value: String, val kind: PlaybackStatKind)

/** 编排好的静态回放计划（加载旅程时一次性计算）。 */
data class PlaybackPlan(
    val trip: TripDTO,
    val isOrganization: Boolean,
    val spaceName: String,
    val tripColorHex: String,
    val stops: List<PlaybackStop>,
    val legs: List<PlaybackLeg>,
    val slides: List<PlaybackSlide>,
    val covers: List<MediaDTO>,
    val stopBaseDrawnRoutes: List<List<LatLng>>,
    val plannedRoutePoints: List<LatLng>,
    val summaryStats: List<PlaybackSummaryStat>,
)

/** 回放界面的不可变状态快照（下沉至 `TripPlaybackOverlay` 内部收集，避免牵连外层壳重组）。 */
data class TripPlaybackUiState(
    val trip: TripDTO,
    val spaceName: String,
    val isOrganization: Boolean,
    val tripColorHex: String,
    val stops: List<PlaybackStop>,
    val slides: List<PlaybackSlide>,
    val covers: List<MediaDTO>,
    val summaryStats: List<PlaybackSummaryStat>,
    val slideIndex: Int,
    val slideElapsed: Double,
    val slideDuration: Double?,
    val photoIndex: Int,
    val isPlaying: Boolean,
    val isPresentingStage: Boolean,
    val isCardCollapsed: Boolean,
    val speed: Double,
    val isFlyover: Boolean,
    val activeMode: RouteMode,
    val currentClock: PlaybackClock?,
) {
    val currentSlide: PlaybackSlide?
        get() = slides.getOrNull(slideIndex)

    val currentStop: PlaybackStop?
        get() = (currentSlide as? PlaybackSlide.Stop)?.let { stops.getOrNull(it.stopIndex) }

    val speedLabel: String
        get() = PlaybackSettings.formatSpeedLabel(speed)

    fun progressAmount(index: Int): Float {
        if (index < slideIndex) return 1f
        if (index > slideIndex) return 0f
        val duration = slideDuration ?: return 1f
        if (duration <= 0.0) return 1f
        return (slideElapsed / duration).coerceIn(0.0, 1.0).toFloat()
    }
}

/** 回放界面交互回调集合（纯参数传递，便于预览与无 Hilt 插桩测试）。 */
data class PlaybackUiActions(
    val onTogglePlayPause: () -> Unit = {},
    val onReplay: () -> Unit = {},
    val onNextSlide: () -> Unit = {},
    val onPreviousSlide: () -> Unit = {},
    val onStepDay: (Int) -> Unit = {},
    val onJumpToSlide: (Int, Boolean?, Boolean) -> Unit = { _, _, _ -> },
    val onSelectPhoto: (Int) -> Unit = {},
    val onStepPhoto: (Int) -> Unit = {},
    val onCycleSpeed: () -> Unit = {},
    val onToggleFlyover: () -> Unit = {},
    val onSetStagePresentation: (Boolean) -> Unit = {},
    val onSetCardCollapsed: (Boolean) -> Unit = {},
    val onPauseForBackground: () -> Unit = {},
    val onClose: () -> Unit = {},
)
