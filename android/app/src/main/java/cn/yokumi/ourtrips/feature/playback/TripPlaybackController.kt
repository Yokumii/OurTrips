package cn.yokumi.ourtrips.feature.playback

import cn.yokumi.ourtrips.core.data.preferences.PlaybackSettings
import cn.yokumi.ourtrips.core.data.preferences.PlaybackSettingsStore
import cn.yokumi.ourtrips.core.geo.LatLng
import cn.yokumi.ourtrips.core.media.MediaPreloader
import cn.yokumi.ourtrips.core.model.PlaybackCameraCommand
import cn.yokumi.ourtrips.core.model.PlaybackCameraEvent
import cn.yokumi.ourtrips.core.model.PlaybackCameraTransition
import cn.yokumi.ourtrips.core.model.PlaybackMapOverlay
import cn.yokumi.ourtrips.core.model.PlaybackStopDot
import cn.yokumi.ourtrips.core.model.PlaybackStopDotState
import cn.yokumi.ourtrips.core.model.PlaybackStopLabel
import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import kotlin.math.abs
import kotlin.math.floor
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 逐站回放核心状态机与 30fps 编排控制器（对齐 Web `trip-map/player` 与 iOS `TripPlaybackEngine`）：
 * - 低频 `isActive` / `uiState` 仅在切页、切图、分钟级时钟变更或用户操作时更新；
 * - 高频 `slideProgress` 与 `mapOverlay` 分别下沉至进度条绘制层与双地图引擎消费，避免 30fps 整树重组；
 * - 通过注入 `nowMillis`、`PlaybackSettingsStore` 与 `MediaPreloader` 实现确定性本地 JVM 单测。
 */
class TripPlaybackController(
    private val scope: CoroutineScope,
    private val settingsStore: PlaybackSettingsStore,
    private val mediaPreloader: MediaPreloader,
    private val preloadDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private val _isActive = MutableStateFlow(false)
    val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

    private val _uiState = MutableStateFlow<TripPlaybackUiState?>(null)
    val uiState: StateFlow<TripPlaybackUiState?> = _uiState.asStateFlow()

    private val _slideProgress = MutableStateFlow(0f)
    val slideProgress: StateFlow<Float> = _slideProgress.asStateFlow()

    private val _mapOverlay = MutableStateFlow<PlaybackMapOverlay?>(null)
    val mapOverlay: StateFlow<PlaybackMapOverlay?> = _mapOverlay.asStateFlow()

    private var plan: PlaybackPlan? = null
    private var slideIndex: Int = 0
    private var slideElapsed: Double = 0.0
    private var slideDuration: Double? = null
    private var photoIndex: Int = 0
    private var isPlaying: Boolean = false
    private var isPresentingStage: Boolean = false
    private var isCardCollapsed: Boolean = false
    private var speed: Double = PlaybackSettings.DEFAULT_SPEED
    private var isFlyover: Boolean = false

    // 路径绘制与进站/前瞻推进状态
    private var drawnStopIndex: Int = 0
    private var activeLegFrom: Int? = null
    private var activeLegTo: Int? = null
    private var activeLegFraction: Double = 0.0
    private var arrivalDelay: Double = 0.0
    private var arrivalLegFrom: Int? = null
    private var driveElapsed: Double = 0.0
    private var lastCameraFollowEmitMs: Long = Long.MIN_VALUE / 2
    private var cameraRevision: Int = 0
    private var lastCameraEvent: PlaybackCameraEvent? = null
    private var cachedStopDotsKey: StopDotsCacheKey? = null
    private var cachedStopDots: List<PlaybackStopDot> = emptyList()
    private var cachedStopLabelKey: StopLabelCacheKey? = null
    private var cachedActiveStopLabel: PlaybackStopLabel? = null

    // 运行时控制
    private var tickJob: Job? = null
    private var lastTickMs: Long? = null
    private val preloadedPaths = HashSet<String>()
    private var wasPlayingBeforeLightbox: Boolean = false
    private var hasLocalSettingsOverride: Boolean = false

    init {
        scope.launch {
            settingsStore.ensureLoaded()
            if (!hasLocalSettingsOverride) {
                applyPersistedSettings(settingsStore.settings.value)
            }
        }
    }

    /** 加载指定旅程并启动回放；若旅程无有效时刻则返回 false。 */
    fun load(
        trip: TripDTO,
        snapshot: SpaceSnapshotDTO,
        availableYears: List<Int>,
        startIndex: Int = 0,
        startMomentId: String? = null,
    ): Boolean {
        stop()
        applyPersistedSettings(settingsStore.settings.value)

        val builtPlan = PlaybackPlanBuilder.buildPlan(
            trip = trip,
            snapshot = snapshot,
            availableYears = availableYears,
        ) ?: return false

        plan = builtPlan
        isPresentingStage = false
        isCardCollapsed = false
        preloadedPaths.clear()
        wasPlayingBeforeLightbox = false
        _isActive.value = true

        val initialSlide = resolveInitialSlide(
            plan = builtPlan,
            startIndex = startIndex,
            startMomentId = startMomentId,
        )
        jumpToSlide(requested = initialSlide, play = true, animateArrival = false)
        return true
    }

    /** 退出回放并彻底释放定时器与叠加态。 */
    fun stop() {
        stopTickLoop()
        plan = null
        slideIndex = 0
        slideElapsed = 0.0
        slideDuration = null
        photoIndex = 0
        isPlaying = false
        isPresentingStage = false
        isCardCollapsed = false
        drawnStopIndex = 0
        activeLegFrom = null
        activeLegTo = null
        activeLegFraction = 0.0
        arrivalDelay = 0.0
        arrivalLegFrom = null
        driveElapsed = 0.0
        lastCameraEvent = null
        cachedStopDotsKey = null
        cachedStopDots = emptyList()
        cachedStopLabelKey = null
        cachedActiveStopLabel = null
        wasPlayingBeforeLightbox = false
        preloadedPaths.clear()
        _isActive.value = false
        _uiState.value = null
        _slideProgress.value = 0f
        _mapOverlay.value = null
    }

    /** 快照刷新时同步校验：若当前播放旅程已被删除则优雅退出回放。 */
    fun onSnapshotUpdated(snapshot: SpaceSnapshotDTO?) {
        val currentPlan = plan ?: return
        if (snapshot == null || snapshot.trips.none { it.id == currentPlan.trip.id }) {
            stop()
        }
    }

    fun togglePlayPause() {
        val currentPlan = plan ?: return
        if (!isPlaying && slideIndex >= currentPlan.slides.lastIndex) {
            replay()
            return
        }
        isPlaying = !isPlaying
        if (isPlaying) {
            startTickLoopIfNeeded()
        } else {
            stopTickLoop()
        }
        emitUiState()
    }

    fun replay() {
        if (plan == null) return
        val startIdx = if (isPresentingStage) resolveSlideIndex(from = 0, requested = 0) else 0
        jumpToSlide(requested = startIdx, play = true, animateArrival = false)
    }

    fun nextSlide() {
        val currentPlan = plan ?: return
        val target = slideIndex + 1
        if (target >= currentPlan.slides.size) return
        jumpToSlide(requested = target, play = isPlaying, animateArrival = true)
    }

    fun previousSlide() {
        if (plan == null) return
        val target = slideIndex - 1
        if (target < 0) return
        jumpToSlide(requested = target, play = isPlaying, animateArrival = false)
    }

    fun stepDay(direction: Int) {
        val currentPlan = plan ?: return
        val slides = currentPlan.slides
        val openers = slides.indices.filter { idx ->
            if (isPresentingStage) {
                !slides[idx].isDayOpener && idx > 0 && slides[idx - 1].isDayOpener
            } else {
                slides[idx].isDayOpener
            }
        }
        val target = if (direction > 0) {
            openers.firstOrNull { it > slideIndex } ?: slides.lastIndex
        } else {
            openers.lastOrNull { it < slideIndex } ?: 0
        }
        jumpToSlide(requested = target, play = isPlaying, animateArrival = false)
    }

    fun cycleSpeed() {
        val speeds = PlaybackSettings.SUPPORTED_SPEEDS
        val idx = speeds.indexOfFirst { abs(it - speed) < 0.01 }.takeIf { it >= 0 } ?: 0
        val nextSpeed = speeds[(idx + 1) % speeds.size]
        speed = nextSpeed
        hasLocalSettingsOverride = true
        scope.launch { settingsStore.update { it.copy(speed = nextSpeed) } }
        emitUiState()
    }

    fun toggleFlyover() {
        val nextFlyover = !isFlyover
        isFlyover = nextFlyover
        hasLocalSettingsOverride = true
        scope.launch { settingsStore.update { it.copy(isFlyover = nextFlyover) } }
        if (plan != null) {
            emitOverlayAndUi(cameraTransition = PlaybackCameraTransition.SLIDE_CHANGE)
        }
    }

    fun setStagePresentation(presenting: Boolean) {
        val currentPlan = plan ?: return
        if (isPresentingStage == presenting) return
        isPresentingStage = presenting
        if (presenting) {
            isCardCollapsed = false
            if (currentPlan.slides[slideIndex].isDayOpener) {
                val resolved = resolveSlideIndex(from = slideIndex, requested = slideIndex + 1)
                jumpToSlide(requested = resolved, play = isPlaying, animateArrival = false)
                return
            }
        }
        emitOverlayAndUi(cameraTransition = PlaybackCameraTransition.SLIDE_CHANGE)
    }

    fun setCardCollapsed(collapsed: Boolean) {
        if (plan == null || isCardCollapsed == collapsed) return
        isCardCollapsed = collapsed
        emitOverlayAndUi(cameraTransition = PlaybackCameraTransition.SLIDE_CHANGE)
    }

    fun pauseForLightbox() {
        wasPlayingBeforeLightbox = isPlaying
        if (isPlaying) {
            isPlaying = false
            stopTickLoop()
            emitUiState()
        }
    }

    fun resumeAfterLightboxIfNeeded() {
        if (!wasPlayingBeforeLightbox) return
        wasPlayingBeforeLightbox = false
        val currentPlan = plan ?: return
        if (slideIndex < currentPlan.slides.lastIndex) {
            isPlaying = true
            startTickLoopIfNeeded()
            emitUiState()
        }
    }

    /** 应用退至后台时暂停播放，避免后台持续占用渲染与电量。 */
    fun pauseForBackground() {
        if (isPlaying) {
            isPlaying = false
            stopTickLoop()
            emitUiState()
        }
    }

    fun selectPhoto(index: Int) {
        val stop = currentStopOrNull() ?: return
        if (index !in stop.images.indices) return
        photoIndex = index
        val totalDur = slideDuration
        if (totalDur != null) {
            val contentDur = (totalDur - arrivalDelay).coerceAtLeast(0.1)
            val share = index.toDouble() / stop.images.size.coerceAtLeast(1).toDouble()
            slideElapsed = arrivalDelay + contentDur * share
        }
        _slideProgress.value = computeSlideProgress()
        emitUiState()
    }

    fun stepPhoto(direction: Int) {
        val stop = currentStopOrNull()
        if (stop == null) {
            if (direction > 0) nextSlide() else previousSlide()
            return
        }
        val next = photoIndex + direction
        if (next in stop.images.indices) {
            selectPhoto(next)
        } else if (direction > 0) {
            nextSlide()
        } else {
            val oldIndex = slideIndex
            previousSlide()
            val prevStop = currentStopOrNull()
            if (slideIndex != oldIndex && prevStop != null && prevStop.images.size > 1) {
                selectPhoto(prevStop.images.lastIndex)
            }
        }
    }

    fun jumpToSlide(requested: Int, play: Boolean? = null, animateArrival: Boolean = false) {
        val currentPlan = plan ?: return
        if (currentPlan.slides.isEmpty()) return

        val clampedReq = requested.coerceIn(0, currentPlan.slides.lastIndex)
        val targetIndex = resolveSlideIndex(from = slideIndex, requested = clampedReq)
        val slide = currentPlan.slides[targetIndex]

        if (play != null) {
            isPlaying = play
        }

        val previousDrawnStop = drawnStopIndex
        slideIndex = targetIndex
        slideElapsed = 0.0
        driveElapsed = 0.0
        photoIndex = 0
        arrivalDelay = 0.0
        arrivalLegFrom = null
        activeLegFrom = null
        activeLegTo = null
        activeLegFraction = 0.0

        when (slide) {
            PlaybackSlide.Intro -> {
                drawnStopIndex = 0
                slideDuration = PlaybackPlanBuilder.INTRO_DURATION_SEC
            }

            is PlaybackSlide.Day -> {
                val beforeDayStop = (slide.firstStopIndex - 1).coerceAtLeast(0)
                drawnStopIndex = if (animateArrival) {
                    previousDrawnStop.coerceIn(beforeDayStop, slide.firstStopIndex)
                } else {
                    beforeDayStop
                }
                slideDuration = PlaybackPlanBuilder.dayDuration(slide.placeNames)
            }

            is PlaybackSlide.Stop -> {
                val stopIdx = slide.stopIndex
                val stop = currentPlan.stops[stopIdx]
                val baseDur = PlaybackPlanBuilder.baseStopDuration(stop)
                val incomingLeg = if (stopIdx > 0) currentPlan.legs.getOrNull(stopIdx - 1) else null
                val canAnimateLeg = animateArrival &&
                    stopIdx > 0 &&
                    previousDrawnStop < stopIdx &&
                    incomingLeg != null &&
                    !incomingLeg.isZeroLength

                if (canAnimateLeg) {
                    val legDur = PlaybackPlanBuilder.legDuration(incomingLeg.distanceKm)
                    arrivalDelay = legDur
                    arrivalLegFrom = stopIdx - 1
                    drawnStopIndex = stopIdx - 1
                    activeLegFrom = stopIdx - 1
                    activeLegTo = stopIdx
                    activeLegFraction = 0.0
                    slideDuration = baseDur + legDur
                } else {
                    drawnStopIndex = stopIdx
                    slideDuration = baseDur
                }
            }

            PlaybackSlide.Summary -> {
                drawnStopIndex = currentPlan.stops.lastIndex.coerceAtLeast(0)
                slideDuration = null
                isPlaying = false
            }
        }

        preloadNextStopMedia(currentPlan)
        _slideProgress.value = computeSlideProgress()
        emitOverlayAndUi(cameraTransition = PlaybackCameraTransition.SLIDE_CHANGE)

        if (isPlaying && slideDuration != null) {
            startTickLoopIfNeeded()
        } else {
            stopTickLoop()
        }
    }

    private fun applyPersistedSettings(persisted: PlaybackSettings) {
        speed = persisted.speed
        isFlyover = persisted.isFlyover
    }

    private fun resolveInitialSlide(plan: PlaybackPlan, startIndex: Int, startMomentId: String?): Int {
        if (startMomentId != null) {
            val stopIdx = plan.stops.indexOfFirst { it.id == startMomentId }
            if (stopIdx >= 0) {
                val match = plan.slides.indexOfFirst { it is PlaybackSlide.Stop && it.stopIndex == stopIdx }
                if (match >= 0) return match
            }
        }
        if (startIndex > 0 && plan.stops.isNotEmpty()) {
            val clampedStop = startIndex.coerceAtMost(plan.stops.lastIndex)
            val match = plan.slides.indexOfFirst { it is PlaybackSlide.Stop && it.stopIndex == clampedStop }
            if (match >= 0) return match
        }
        return 0
    }

    private fun resolveSlideIndex(from: Int, requested: Int): Int {
        val currentPlan = plan ?: return requested
        if (!isPresentingStage) return requested
        var idx = requested
        val dir = if (requested < from) -1 else 1
        while (idx in currentPlan.slides.indices && currentPlan.slides[idx].isDayOpener) {
            val next = idx + dir
            if (next !in currentPlan.slides.indices) break
            idx = next
        }
        return idx
    }

    private fun startTickLoopIfNeeded() {
        if (tickJob != null) return
        lastTickMs = nowMillis()
        tickJob = scope.launch {
            while (isActive) {
                delay(TICK_INTERVAL_MS.milliseconds)
                if (!isActive || !isPlaying || plan == null) break
                tick()
            }
        }
    }

    private fun stopTickLoop() {
        tickJob?.cancel()
        tickJob = null
        lastTickMs = null
    }

    private fun tick() {
        val currentPlan = plan ?: return
        val now = nowMillis()
        val rawDt = lastTickMs?.let { (now - it) / 1000.0 } ?: (TICK_INTERVAL_MS / 1000.0)
        lastTickMs = now
        val dt = rawDt.coerceIn(MIN_TICK_DT_SEC, MAX_TICK_DT_SEC) * speed

        val slide = currentPlan.slides.getOrNull(slideIndex)
        val duration = slideDuration
        if (slide == null || duration == null) {
            isPlaying = false
            stopTickLoop()
            _slideProgress.value = 1f
            emitUiState()
            return
        }

        slideElapsed += dt
        driveElapsed += dt

        var shouldUpdateOverlay = false
        var shouldFollowCamera = false
        var forceCameraRefresh = false
        var photoChanged = false

        if (slide is PlaybackSlide.Stop) {
            val stopIdx = slide.stopIndex
            val incomingFrom = arrivalLegFrom

            if (arrivalDelay > 0.0 && incomingFrom != null) {
                val rawT = (driveElapsed / arrivalDelay.coerceAtLeast(0.001)).coerceAtMost(1.0)
                if (rawT >= 1.0) {
                    drawnStopIndex = stopIdx
                    arrivalLegFrom = null
                    activeLegFrom = null
                    activeLegTo = null
                    activeLegFraction = 0.0
                    forceCameraRefresh = true
                } else {
                    activeLegFrom = incomingFrom
                    activeLegTo = stopIdx
                    activeLegFraction = PlaybackPlanBuilder.easeInOut(rawT)
                }
                shouldUpdateOverlay = true
                shouldFollowCamera = true
            }

            val stop = currentPlan.stops[stopIdx]
            if (stop.images.size > 1) {
                val contentDur = (duration - arrivalDelay).coerceAtLeast(0.1)
                val share = ((slideElapsed - arrivalDelay) / contentDur).coerceIn(0.0, 0.9999)
                val nextPhotoIdx = floor(share * stop.images.size).toInt().coerceAtMost(stop.images.lastIndex)
                if (nextPhotoIdx != photoIndex) {
                    photoIndex = nextPhotoIdx
                    photoChanged = true
                }
            }
        }

        if (slideElapsed >= duration) {
            if (slideIndex + 1 < currentPlan.slides.size) {
                jumpToSlide(requested = slideIndex + 1, play = true, animateArrival = true)
            } else {
                isPlaying = false
                stopTickLoop()
                _slideProgress.value = 1f
                emitUiState()
            }
            return
        }

        _slideProgress.value = computeSlideProgress()

        if (shouldUpdateOverlay) {
            val throttleOk = forceCameraRefresh || (now - lastCameraFollowEmitMs) >= CAMERA_FOLLOW_THROTTLE_MS
            val cameraTransition = if (shouldFollowCamera && throttleOk) {
                lastCameraFollowEmitMs = now
                PlaybackCameraTransition.FOLLOW_TICK
            } else {
                null
            }
            val overlay = synthesizeMapOverlay(plan = currentPlan, cameraTransition = cameraTransition)
            _mapOverlay.value = overlay
            val nextClock = computeCurrentClock(currentPlan)
            val prevUi = _uiState.value
            if (prevUi == null || photoChanged || prevUi.activeMode != overlay.activeMode ||
                prevUi.currentClock != nextClock
            ) {
                emitUiState(activeModeOverride = overlay.activeMode, clockOverride = nextClock)
            }
        } else if (photoChanged) {
            emitUiState()
        }
    }

    private fun computeSlideProgress(): Float {
        val duration = slideDuration ?: return 1f
        if (duration <= 0.0) return 1f
        return (slideElapsed / duration).coerceIn(0.0, 1.0).toFloat()
    }

    private fun emitOverlayAndUi(cameraTransition: PlaybackCameraTransition?) {
        val currentPlan = plan
        if (currentPlan == null) {
            _mapOverlay.value = null
            _uiState.value = null
            _slideProgress.value = 0f
            return
        }
        val overlay = synthesizeMapOverlay(plan = currentPlan, cameraTransition = cameraTransition)
        _mapOverlay.value = overlay
        emitUiState(activeModeOverride = overlay.activeMode)
    }

    private fun emitUiState(activeModeOverride: RouteMode? = null, clockOverride: PlaybackClock? = null) {
        val currentPlan = plan
        if (currentPlan == null) {
            _uiState.value = null
            return
        }
        val mode = activeModeOverride ?: _mapOverlay.value?.activeMode ?: RouteMode.CAR
        _uiState.value = TripPlaybackUiState(
            trip = currentPlan.trip,
            spaceName = currentPlan.spaceName,
            isOrganization = currentPlan.isOrganization,
            tripColorHex = currentPlan.tripColorHex,
            stops = currentPlan.stops,
            slides = currentPlan.slides,
            covers = currentPlan.covers,
            summaryStats = currentPlan.summaryStats,
            slideIndex = slideIndex,
            photoIndex = photoIndex,
            isPlaying = isPlaying,
            isPresentingStage = isPresentingStage,
            isCardCollapsed = isCardCollapsed,
            speed = speed,
            isFlyover = isFlyover,
            activeMode = mode,
            currentClock = clockOverride ?: computeCurrentClock(currentPlan),
        )
    }

    private fun synthesizeMapOverlay(
        plan: PlaybackPlan,
        cameraTransition: PlaybackCameraTransition?,
    ): PlaybackMapOverlay {
        val baseIdx = drawnStopIndex.coerceIn(0, plan.stopBaseDrawnRoutes.lastIndex.coerceAtLeast(0))
        val drawn = ArrayList(plan.stopBaseDrawnRoutes.getOrElse(baseIdx) { emptyList() })

        var tipCoord: LatLng? = null
        var activeMode = RouteMode.CAR
        var activeHeading = 0.0

        val legFrom = activeLegFrom
        val legTo = activeLegTo
        val movingLeg = if (legFrom != null && legTo == legFrom + 1) plan.legs.getOrNull(legFrom) else null
        if (movingLeg != null) {
            activeMode = movingLeg.mode
            val walked = movingLeg.line.walk(activeLegFraction)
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

        val currentSlide = plan.slides.getOrNull(slideIndex)
        val activeStopIdx = (currentSlide as? PlaybackSlide.Stop)?.stopIndex
        val dotsKey = StopDotsCacheKey(
            activeStopIndex = activeStopIdx,
            drawnStopIndex = drawnStopIndex,
            isMoving = activeLegFrom != null,
        )
        val dots = if (dotsKey == cachedStopDotsKey) {
            cachedStopDots
        } else {
            buildStopDots(plan = plan, activeStopIdx = activeStopIdx).also {
                cachedStopDotsKey = dotsKey
                cachedStopDots = it
            }
        }

        val labelKey = StopLabelCacheKey(activeStopIndex = activeStopIdx)
        val activeStopLabel = if (labelKey == cachedStopLabelKey) {
            cachedActiveStopLabel
        } else {
            currentStopOrNull()?.let { activeStop ->
                val coord = activeStop.coordinate
                val text = activeStop.shortPlaceName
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
            val command = buildCameraCommand(plan = plan, tip = tipCoord, heading = activeHeading)
            cameraRevision += 1
            PlaybackCameraEvent(
                revision = cameraRevision,
                command = command,
                transition = cameraTransition ?: PlaybackCameraTransition.SLIDE_CHANGE,
            ).also { lastCameraEvent = it }
        } else {
            previousEvent
        }

        val bottomInsetDp = computeBottomInsetHintDp(plan = plan, slide = currentSlide)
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
            bottomInsetHintDp = bottomInsetDp,
        )
    }

    private fun buildCameraCommand(plan: PlaybackPlan, tip: LatLng?, heading: Double): PlaybackCameraCommand {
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

    private fun computeBottomInsetHintDp(plan: PlaybackPlan, slide: PlaybackSlide?): Float = when {
        isPresentingStage -> when (slide) {
            PlaybackSlide.Intro, PlaybackSlide.Summary -> 80f
            else -> 430f
        }

        isCardCollapsed -> 110f

        slide is PlaybackSlide.Stop && plan.stops.getOrNull(slide.stopIndex)?.images?.isNotEmpty() == true -> 365f

        slide is PlaybackSlide.Summary -> 330f

        slide is PlaybackSlide.Intro -> 285f

        else -> 235f
    }

    private fun computeCurrentClock(plan: PlaybackPlan): PlaybackClock? {
        if (plan.stops.isEmpty()) return null
        val fromIdx = activeLegFrom
        val toIdx = activeLegTo
        if (fromIdx != null && toIdx != null && fromIdx in plan.stops.indices && toIdx in plan.stops.indices) {
            return PlaybackPlanBuilder.interpolateClock(
                from = plan.stops[fromIdx],
                to = plan.stops[toIdx],
                fraction = activeLegFraction,
            )
        }
        return when (val slide = plan.slides.getOrNull(slideIndex)) {
            PlaybackSlide.Intro -> {
                val first = plan.stops.first()
                PlaybackClock(day = first.day, dateKey = first.dateKey, time = first.time)
            }

            is PlaybackSlide.Day -> {
                val time = plan.stops.getOrNull(slide.firstStopIndex)?.time
                PlaybackClock(day = slide.day, dateKey = slide.dateKey, time = time)
            }

            is PlaybackSlide.Stop -> {
                val stop = plan.stops.getOrNull(slide.stopIndex) ?: plan.stops.first()
                PlaybackClock(day = stop.day, dateKey = stop.dateKey, time = stop.time)
            }

            PlaybackSlide.Summary -> {
                val last = plan.stops.last()
                PlaybackClock(day = last.day, dateKey = last.dateKey, time = last.time)
            }

            null -> {
                val clamped = plan.stops[drawnStopIndex.coerceIn(0, plan.stops.lastIndex)]
                PlaybackClock(day = clamped.day, dateKey = clamped.dateKey, time = clamped.time)
            }
        }
    }

    private fun buildStopDots(plan: PlaybackPlan, activeStopIdx: Int?): List<PlaybackStopDot> {
        val dots = ArrayList<PlaybackStopDot>()
        val seenDotIndexByPlace = HashMap<String, Int>()
        for (stop in plan.stops) {
            val coord = stop.coordinate ?: continue
            val placeKey = stop.place?.id ?: stop.id
            val state = when {
                stop.stopIndex == activeStopIdx && activeLegFrom == null -> PlaybackStopDotState.CURRENT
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

    private fun currentStopOrNull(): PlaybackStop? {
        val currentPlan = plan ?: return null
        val slide = currentPlan.slides.getOrNull(slideIndex) as? PlaybackSlide.Stop ?: return null
        return currentPlan.stops.getOrNull(slide.stopIndex)
    }

    private fun preloadNextStopMedia(plan: PlaybackPlan) {
        val upcoming = plan.slides.drop(slideIndex + 1).firstOrNull { it is PlaybackSlide.Stop } as? PlaybackSlide.Stop
            ?: return
        val nextStop = plan.stops.getOrNull(upcoming.stopIndex) ?: return
        for (item in nextStop.images) {
            val candidates = listOf(item.url, item.thumbUrl).filter { it.isNotBlank() }
            for (path in candidates) {
                if (preloadedPaths.add(path)) {
                    scope.launch(preloadDispatcher) {
                        runCatching { mediaPreloader.preload(path = path, mimeTypeHint = item.mimeType) }
                    }
                }
            }
        }
    }

    private data class StopDotsCacheKey(val activeStopIndex: Int?, val drawnStopIndex: Int, val isMoving: Boolean)

    private data class StopLabelCacheKey(val activeStopIndex: Int?)

    companion object {
        private const val TICK_INTERVAL_MS: Long = 33L
        private const val MIN_TICK_DT_SEC: Double = 0.001
        private const val MAX_TICK_DT_SEC: Double = 0.08
        private const val CAMERA_FOLLOW_THROTTLE_MS: Long = 220L
        private val DEFAULT_FOCUS_COORD = LatLng(latitude = 35.0, longitude = 105.0)
    }
}
