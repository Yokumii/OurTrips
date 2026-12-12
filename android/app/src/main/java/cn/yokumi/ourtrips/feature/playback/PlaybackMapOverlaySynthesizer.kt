package cn.yokumi.ourtrips.feature.playback

import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.model.PlaybackCameraCommand
import cn.yokumi.ourtrips.core.model.PlaybackCameraEvent
import cn.yokumi.ourtrips.core.model.PlaybackCameraTransition
import cn.yokumi.ourtrips.core.model.PlaybackMapOverlay
import cn.yokumi.ourtrips.core.model.PlaybackStopDot
import cn.yokumi.ourtrips.core.model.PlaybackStopDotState
import cn.yokumi.ourtrips.core.model.PlaybackStopLabel
import cn.yokumi.ourtrips.core.model.RouteMode

/** 回放地图叠层合成所需的当前播放游标快照。 */
internal data class PlaybackOverlayCursor(
    val slideIndex: Int,
    val drawnStopIndex: Int,
    val activeLegFrom: Int?,
    val activeLegTo: Int?,
    val activeLegFraction: Double,
    val isFlyover: Boolean,
)

/**
 * 逐站回放地图叠层合成器：
 * 负责将 [PlaybackPlan] 与当前播放游标映射为 [PlaybackMapOverlay]，
 * 并在行驶期间复用未变化的 `stopDots` / `activeStopLabel` 引用及单调递增的相机事件版本。
 */
internal class PlaybackMapOverlaySynthesizer {
    private var cameraRevision: Int = 0
    private var lastCameraEvent: PlaybackCameraEvent? = null
    private var cachedStopDotsKey: StopDotsCacheKey? = null
    private var cachedStopDots: List<PlaybackStopDot> = emptyList()
    private var cachedStopLabelKey: StopLabelCacheKey? = null
    private var cachedActiveStopLabel: PlaybackStopLabel? = null

    fun reset() {
        lastCameraEvent = null
        cachedStopDotsKey = null
        cachedStopDots = emptyList()
        cachedStopLabelKey = null
        cachedActiveStopLabel = null
    }

    fun synthesize(
        plan: PlaybackPlan,
        cursor: PlaybackOverlayCursor,
        cameraTransition: PlaybackCameraTransition?,
    ): PlaybackMapOverlay {
        val baseIdx = cursor.drawnStopIndex.coerceIn(0, plan.stopBaseDrawnRoutes.lastIndex.coerceAtLeast(0))
        val drawn = ArrayList(plan.stopBaseDrawnRoutes.getOrElse(baseIdx) { emptyList() })

        var tipCoord: LatLng? = null
        var activeMode = RouteMode.CAR
        var activeHeading = 0.0

        val legFrom = cursor.activeLegFrom
        val legTo = cursor.activeLegTo
        val movingLeg = if (legFrom != null && legTo == legFrom + 1) plan.legs.getOrNull(legFrom) else null
        if (movingLeg != null) {
            activeMode = movingLeg.mode
            val walked = movingLeg.line.walk(cursor.activeLegFraction)
            if (walked != null) {
                if (drawn.isEmpty()) {
                    drawn.addAll(walked.passed)
                } else {
                    for (i in 1 until walked.passed.size) {
                        drawn.add(walked.passed[i])
                    }
                }
                tipCoord = walked.tip
                activeHeading = walked.headingDegrees ?: movingLeg.headingDegrees
            }
        } else if (baseIdx in plan.stops.indices) {
            tipCoord = plan.stops[baseIdx].coordinate
            val incoming = if (baseIdx > 0) plan.legs.getOrNull(baseIdx - 1) else null
            val outgoing = plan.legs.getOrNull(baseIdx)
            when {
                incoming != null && !incoming.isZeroLength -> {
                    activeMode = incoming.mode
                    activeHeading = incoming.headingDegrees
                }

                outgoing != null && !outgoing.isZeroLength -> {
                    activeMode = outgoing.mode
                    activeHeading = outgoing.headingDegrees
                }

                incoming != null -> {
                    activeMode = incoming.mode
                    activeHeading = incoming.headingDegrees
                }

                outgoing != null -> {
                    activeMode = outgoing.mode
                    activeHeading = outgoing.headingDegrees
                }
            }
        }

        val currentSlide = plan.slides.getOrNull(cursor.slideIndex)
        val activeStopIdx = (currentSlide as? PlaybackSlide.Stop)?.stopIndex
        val dotsKey = StopDotsCacheKey(
            activeStopIndex = activeStopIdx,
            drawnStopIndex = cursor.drawnStopIndex,
            isMoving = cursor.activeLegFrom != null,
        )
        val dots = if (dotsKey == cachedStopDotsKey) {
            cachedStopDots
        } else {
            buildStopDots(
                plan = plan,
                activeStopIdx = activeStopIdx,
                drawnStopIndex = cursor.drawnStopIndex,
                isMoving = cursor.activeLegFrom != null,
            ).also {
                cachedStopDotsKey = dotsKey
                cachedStopDots = it
            }
        }

        val labelKey = StopLabelCacheKey(activeStopIndex = activeStopIdx)
        val activeStopLabel = if (labelKey == cachedStopLabelKey) {
            cachedActiveStopLabel
        } else {
            val activeStop = activeStopIdx?.let { plan.stops.getOrNull(it) }
            activeStop?.let { stop ->
                val coord = stop.coordinate
                val text = stop.shortPlaceName
                if (coord != null && !text.isNullOrEmpty()) {
                    PlaybackStopLabel(coordinate = coord, text = text)
                } else {
                    null
                }
            }.also {
                cachedStopLabelKey = labelKey
                cachedActiveStopLabel = it
            }
        }

        val previousEvent = lastCameraEvent
        val cameraEvent = if (cameraTransition != null || previousEvent == null) {
            val command = buildCameraCommand(
                plan = plan,
                slideIndex = cursor.slideIndex,
                isFlyover = cursor.isFlyover,
                tip = tipCoord,
                heading = activeHeading,
            )
            cameraRevision += 1
            PlaybackCameraEvent(
                revision = cameraRevision,
                command = command,
                transition = cameraTransition ?: PlaybackCameraTransition.SLIDE_CHANGE,
            ).also { lastCameraEvent = it }
        } else {
            previousEvent
        }

        val showTip = when (currentSlide) {
            PlaybackSlide.Intro, PlaybackSlide.Summary -> null
            else -> tipCoord
        }

        return PlaybackMapOverlay(
            tripColorHex = plan.tripColorHex,
            plannedRoute = plan.plannedRoutePoints,
            drawnRoute = drawn,
            activeTip = showTip,
            activeMode = activeMode,
            stopDots = dots,
            activeStopLabel = activeStopLabel,
            cameraEvent = cameraEvent,
        )
    }

    private fun buildCameraCommand(
        plan: PlaybackPlan,
        slideIndex: Int,
        isFlyover: Boolean,
        tip: LatLng?,
        heading: Double,
    ): PlaybackCameraCommand {
        val allPoints = plan.plannedRoutePoints.ifEmpty { plan.stops.mapNotNull { it.coordinate } }
        return when (val slide = plan.slides.getOrNull(slideIndex)) {
            PlaybackSlide.Intro, PlaybackSlide.Summary, null -> PlaybackCameraCommand.Overview(points = allPoints)

            is PlaybackSlide.Day -> {
                val stretch = stretchPoints(plan = plan, stopIdx = slide.firstStopIndex)
                val focus = tip ?: stretch.firstOrNull() ?: allPoints.firstOrNull() ?: DEFAULT_FOCUS_COORD
                PlaybackCameraCommand.Follow(
                    tip = focus,
                    stretch = stretch,
                    headingDegrees = heading,
                    flyover = isFlyover,
                )
            }

            is PlaybackSlide.Stop -> {
                val stretch = stretchPoints(plan = plan, stopIdx = slide.stopIndex)
                val stopPoint = plan.stops.getOrNull(slide.stopIndex)?.coordinate
                val focus = tip ?: stopPoint ?: allPoints.firstOrNull() ?: DEFAULT_FOCUS_COORD
                PlaybackCameraCommand.Follow(
                    tip = focus,
                    stretch = stretch,
                    headingDegrees = heading,
                    flyover = isFlyover,
                )
            }
        }
    }

    private fun stretchPoints(plan: PlaybackPlan, stopIdx: Int): List<LatLng> {
        val incoming = if (stopIdx > 0) plan.legs.getOrNull(stopIdx - 1) else null
        if (incoming != null && !incoming.isZeroLength) {
            return incoming.line.coordinates
        }
        val outgoing = plan.legs.getOrNull(stopIdx)
        if (outgoing != null && !outgoing.isZeroLength) {
            return outgoing.line.coordinates
        }
        plan.stops.getOrNull(stopIdx)?.coordinate?.let { return listOf(it) }
        return plan.plannedRoutePoints
    }

    private fun buildStopDots(
        plan: PlaybackPlan,
        activeStopIdx: Int?,
        drawnStopIndex: Int,
        isMoving: Boolean,
    ): List<PlaybackStopDot> {
        val dots = ArrayList<PlaybackStopDot>()
        val seenDotIndexByPlace = HashMap<String, Int>()
        for (stop in plan.stops) {
            val coord = stop.coordinate ?: continue
            val placeKey = stop.place?.id ?: stop.id
            val state = when {
                stop.stopIndex == activeStopIdx && !isMoving -> PlaybackStopDotState.CURRENT
                stop.stopIndex <= drawnStopIndex -> PlaybackStopDotState.VISITED
                else -> PlaybackStopDotState.UPCOMING
            }
            val existingIdx = seenDotIndexByPlace[placeKey]
            if (existingIdx != null) {
                val prev = dots[existingIdx].state
                val merged = when {
                    prev == PlaybackStopDotState.CURRENT || state == PlaybackStopDotState.CURRENT ->
                        PlaybackStopDotState.CURRENT

                    prev == PlaybackStopDotState.VISITED || state == PlaybackStopDotState.VISITED ->
                        PlaybackStopDotState.VISITED

                    else -> PlaybackStopDotState.UPCOMING
                }
                dots[existingIdx] = PlaybackStopDot(
                    coordinate = coord,
                    state = merged,
                )
            } else {
                seenDotIndexByPlace[placeKey] = dots.size
                dots.add(
                    PlaybackStopDot(
                        coordinate = coord,
                        state = state,
                    ),
                )
            }
        }
        return dots
    }

    private data class StopDotsCacheKey(val activeStopIndex: Int?, val drawnStopIndex: Int, val isMoving: Boolean)

    private data class StopLabelCacheKey(val activeStopIndex: Int?)

    companion object {
        private val DEFAULT_FOCUS_COORD = LatLng(latitude = 35.0, longitude = 105.0)
    }
}
