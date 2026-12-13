package cn.yokumi.ourtrips.feature.playback.export

import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.geo.GeoMath
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.feature.playback.PlaybackClock
import cn.yokumi.ourtrips.feature.playback.PlaybackPlanBuilder
import cn.yokumi.ourtrips.feature.playback.PlaybackSlide
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** 导出画布安全区内边距（像素）。 */
internal data class VideoSafeInsets(val top: Double, val left: Double, val bottom: Double, val right: Double)

/** 单帧业务状态求值结果（纯 Kotlin，便于确定性测试与渲染解耦）。 */
internal data class EvaluatedFrameState(
    val drawnRoute: List<LatLng>,
    val activeTip: LatLng?,
    val activeMode: RouteMode,
    val activeStopIndex: Int?,
    val drawnStopIndex: Int,
    val activePlaceLabel: Pair<LatLng, String>?,
    val clock: PlaybackClock,
    val photoIndex: Int,
    val photoCrossfade: Float,
    val stretchPoints: List<LatLng>,
    val heading: Double?,
)

/** 经过时间轴求值与相机阻尼平滑后的完整帧描述。 */
internal data class PreparedVideoFrame(
    val frameIndex: Int,
    val segmentIndex: Int,
    val segment: TripVideoTimelineSegment,
    val elapsedSec: Double,
    val state: EvaluatedFrameState,
    val camera: VideoCamera,
)

/**
 * 确定性 30fps 视频帧状态求值器（对齐 iOS `TripVideoFrameRenderer.advanceFrame`）：
 * 负责将时间戳映射为路段进站动画、多图淡入切换、滚动时钟、前瞻航向与指数阻尼相机状态。
 */
internal class TripVideoFrameEvaluator(
    private val plan: TripVideoPlan,
    private val config: TripVideoExportConfig,
    private val mapSettings: MapSettings,
    private val use3DBasemap: Boolean,
) {
    val canvasSize: CanvasSize = CanvasSize(
        width = config.aspectRatio.width.toDouble(),
        height = config.aspectRatio.height.toDouble(),
    )

    val safeInsets: VideoSafeInsets = when {
        config.aspectRatio.isPortrait && config.respectsSafeArea -> VideoSafeInsets(
            top = 108.0,
            left = 48.0,
            bottom = 248.0,
            right = 112.0,
        )

        config.aspectRatio.isPortrait -> VideoSafeInsets(
            top = 72.0,
            left = 48.0,
            bottom = 72.0,
            right = 48.0,
        )

        else -> VideoSafeInsets(
            top = 52.0,
            left = 68.0,
            bottom = 52.0,
            right = 68.0,
        )
    }

    val safeRect: CanvasRect = CanvasRect(
        left = safeInsets.left,
        top = safeInsets.top,
        width = canvasSize.width - safeInsets.left - safeInsets.right,
        height = canvasSize.height - safeInsets.top - safeInsets.bottom,
    )

    private var camera: VideoCamera
    private var lastFlyoverHeading: Double = plan.legs.firstOrNull { !it.isZeroLength }?.headingDegrees ?: 0.0

    init {
        val allPoints = plan.plannedRoute.ifEmpty { plan.stops.mapNotNull { it.coordinate } }
        camera = VideoCamera.overview(points = allPoints, mapRect = canvasSize.fullRect())
    }

    /** 未被顶栏与 Story 卡片遮挡的地图主视窗，确保动态路线始终居中呈现。 */
    fun activeMapWindow(slide: PlaybackSlide): CanvasRect = when (slide) {
        PlaybackSlide.Intro, PlaybackSlide.Summary -> safeRect

        is PlaybackSlide.Stop, is PlaybackSlide.Day -> if (config.aspectRatio.isPortrait) {
            CanvasRect(
                left = safeRect.left,
                top = safeRect.top + 130.0,
                width = safeRect.width,
                height = max(360.0, safeRect.height * 0.42),
            )
        } else {
            CanvasRect(
                left = safeRect.left,
                top = safeRect.top + 120.0,
                width = safeRect.width * 0.54,
                height = safeRect.height - 170.0,
            )
        }
    }

    fun initialCamera(): VideoCamera = camera

    /** 推进至第 [frameIndex] 帧（对应时间 [timeSec]），返回完整的帧状态与平滑相机。 */
    fun advanceFrame(timeSec: Double, frameIndex: Int): PreparedVideoFrame {
        val segIdx = segmentIndex(timeSec = timeSec)
        val segment = plan.segments[segIdx]
        val elapsed = max(0.0, timeSec - segment.startTimeSec)

        val state = evaluateFrameState(segment = segment, elapsed = elapsed)
        state.heading?.let { lastFlyoverHeading = it }

        val targetCamera = computeTargetCamera(slide = segment.slide, state = state)
        camera = if (frameIndex == 0) {
            targetCamera
        } else {
            camera.stepTowards(target = targetCamera, dtSec = 1.0 / TripVideoPlan.FPS.toDouble())
        }

        return PreparedVideoFrame(
            frameIndex = frameIndex,
            segmentIndex = segIdx,
            segment = segment,
            elapsedSec = elapsed,
            state = state,
            camera = camera,
        )
    }

    private fun segmentIndex(timeSec: Double): Int {
        for (i in plan.segments.indices) {
            if (timeSec < plan.segments[i].endTimeSec || i == plan.segments.lastIndex) {
                return i
            }
        }
        return plan.segments.lastIndex.coerceAtLeast(0)
    }

    private fun evaluateFrameState(segment: TripVideoTimelineSegment, elapsed: Double): EvaluatedFrameState {
        val firstStop = plan.stops.first()
        val lastStop = plan.stops.last()

        return when (val slide = segment.slide) {
            PlaybackSlide.Intro -> EvaluatedFrameState(
                drawnRoute = emptyList(),
                activeTip = null,
                activeMode = RouteMode.CAR,
                activeStopIndex = null,
                drawnStopIndex = -1,
                activePlaceLabel = null,
                clock = PlaybackClock(day = firstStop.day, dateKey = firstStop.dateKey, time = firstStop.time),
                photoIndex = 0,
                photoCrossfade = 1f,
                stretchPoints = plan.plannedRoute,
                heading = null,
            )

            PlaybackSlide.Summary -> EvaluatedFrameState(
                drawnRoute = plan.plannedRoute,
                activeTip = null,
                activeMode = RouteMode.CAR,
                activeStopIndex = null,
                drawnStopIndex = plan.stops.lastIndex,
                activePlaceLabel = null,
                clock = PlaybackClock(day = lastStop.day, dateKey = lastStop.dateKey, time = lastStop.time),
                photoIndex = 0,
                photoCrossfade = 1f,
                stretchPoints = plan.plannedRoute,
                heading = null,
            )

            is PlaybackSlide.Stop -> evaluateStopState(stopIdx = slide.stopIndex, segment = segment, elapsed = elapsed)

            is PlaybackSlide.Day -> EvaluatedFrameState(
                drawnRoute = emptyList(),
                activeTip = null,
                activeMode = RouteMode.CAR,
                activeStopIndex = null,
                drawnStopIndex = 0,
                activePlaceLabel = null,
                clock = PlaybackClock(day = firstStop.day, dateKey = firstStop.dateKey, time = firstStop.time),
                photoIndex = 0,
                photoCrossfade = 1f,
                stretchPoints = plan.plannedRoute,
                heading = null,
            )
        }
    }

    private fun evaluateStopState(
        stopIdx: Int,
        segment: TripVideoTimelineSegment,
        elapsed: Double,
    ): EvaluatedFrameState {
        val stop = plan.stops[stopIdx]
        var drawnStopIdx = stopIdx
        var drawn = plan.stopBaseRoutes[stopIdx.coerceIn(0, plan.stopBaseRoutes.lastIndex)]
        var tip = stop.coordinate
        var activeMode = RouteMode.CAR
        var clock = PlaybackClock(day = stop.day, dateKey = stop.dateKey, time = stop.time)
        var stretch: List<LatLng> = emptyList()
        var heading: Double? = null

        val legIdx = segment.arrivalLegIndex
        if (legIdx != null &&
            segment.arrivalDelaySec > 0.0 &&
            elapsed < segment.arrivalDelaySec &&
            legIdx in plan.legs.indices
        ) {
            val leg = plan.legs[legIdx]
            val frac = PlaybackPlanBuilder.easeInOut(elapsed / segment.arrivalDelaySec)
            drawnStopIdx = max(0, stopIdx - 1)
            val base = plan.stopBaseRoutes[drawnStopIdx.coerceIn(0, plan.stopBaseRoutes.lastIndex)]
            val walked = leg.line.walk(frac)
            if (walked != null) {
                drawn = if (base.isEmpty()) {
                    walked.passed
                } else {
                    ArrayList<LatLng>(base.size + walked.passed.size).apply {
                        addAll(base)
                        for (i in 1 until walked.passed.size) {
                            add(walked.passed[i])
                        }
                    }
                }
                tip = walked.tip
                if (!leg.isZeroLength) {
                    val ahead = if (frac < 0.85) leg.line.walk(min(1.0, frac + 0.22))?.tip else null
                    heading = if (ahead != null &&
                        hypot(ahead.latitude - walked.tip.latitude, ahead.longitude - walked.tip.longitude) > 1e-4
                    ) {
                        GeoMath.bearingDegrees(from = walked.tip, to = ahead)
                    } else {
                        leg.headingDegrees
                    }
                }
            } else {
                drawn = base
            }
            activeMode = leg.mode
            clock = PlaybackPlanBuilder.interpolateClock(
                from = plan.stops[stopIdx - 1],
                to = stop,
                fraction = frac,
            )
            stretch = leg.line.coordinates
        } else {
            val nextLeg = plan.legs.getOrNull(stopIdx)
            val prevLeg = if (stopIdx > 0) plan.legs.getOrNull(stopIdx - 1) else null
            if (nextLeg != null && !nextLeg.isZeroLength) {
                activeMode = nextLeg.mode
                stretch = nextLeg.line.coordinates
                val contentDur = max(0.2, segment.durationSec - segment.arrivalDelaySec)
                val dwellFrac = max(0.0, elapsed - segment.arrivalDelaySec) / contentDur
                heading = if (stopIdx == 0 || dwellFrac > 0.55) {
                    nextLeg.headingDegrees
                } else if (prevLeg != null && !prevLeg.isZeroLength) {
                    prevLeg.headingDegrees
                } else {
                    null
                }
            } else if (prevLeg != null) {
                activeMode = prevLeg.mode
                stretch = prevLeg.line.coordinates
                if (!prevLeg.isZeroLength) {
                    heading = prevLeg.headingDegrees
                }
            }
        }

        if (stretch.isEmpty()) {
            stop.coordinate?.let { stretch = listOf(it) }
        }

        var photoIdx = 0
        var crossfade = 1f
        if (stop.images.size > 1) {
            val contentDur = max(0.2, segment.durationSec - segment.arrivalDelaySec)
            val contentElapsed = max(0.0, elapsed - segment.arrivalDelaySec)
            val slotDur = contentDur / stop.images.size.toDouble()
            photoIdx = (contentElapsed / max(0.05, slotDur)).toInt().coerceIn(0, stop.images.lastIndex)
            val slotElapsed = contentElapsed - photoIdx * slotDur
            crossfade = (slotElapsed / PHOTO_CROSSFADE_SEC).coerceIn(0.0, 1.0).toFloat()
        }

        val label = stop.coordinate?.let { coord ->
            stop.shortPlaceName?.let { name -> coord to name }
        }

        return EvaluatedFrameState(
            drawnRoute = drawn,
            activeTip = tip,
            activeMode = activeMode,
            activeStopIndex = stopIdx,
            drawnStopIndex = drawnStopIdx,
            activePlaceLabel = label,
            clock = clock,
            photoIndex = photoIdx,
            photoCrossfade = crossfade,
            stretchPoints = stretch,
            heading = heading,
        )
    }

    private fun computeTargetCamera(slide: PlaybackSlide, state: EvaluatedFrameState): VideoCamera {
        val mapWindow = activeMapWindow(slide)
        val allPoints = plan.plannedRoute.ifEmpty { plan.stops.mapNotNull { it.coordinate } }
        return when (slide) {
            PlaybackSlide.Intro, PlaybackSlide.Summary, is PlaybackSlide.Day ->
                VideoCamera.overview(points = allPoints, mapRect = mapWindow)

            is PlaybackSlide.Stop -> {
                val tip = state.activeTip
                if (tip != null) {
                    VideoCamera.follow(
                        tip = tip,
                        stretch = state.stretchPoints,
                        heading = state.heading ?: lastFlyoverHeading,
                        flyover = config.flyover,
                        mapSettings = mapSettings,
                        use3DBasemap = use3DBasemap,
                        mapRect = mapWindow,
                    )
                } else {
                    VideoCamera.overview(points = allPoints, mapRect = mapWindow)
                }
            }
        }
    }

    private companion object {
        const val PHOTO_CROSSFADE_SEC: Double = 0.28
    }
}
