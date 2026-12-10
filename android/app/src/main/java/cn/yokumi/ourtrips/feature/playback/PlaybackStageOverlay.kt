package cn.yokumi.ourtrips.feature.playback

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.outlined.Landscape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.BrandIcon
import cn.yokumi.ourtrips.core.designsystem.BrandIconStyle
import cn.yokumi.ourtrips.core.designsystem.EditorialPrimaryButton
import cn.yokumi.ourtrips.core.designsystem.EditorialSecondaryButton
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaImage
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.text.DateText
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

private const val STAGE_CONTROLS_IDLE_MS = 2_800L
private const val STAGE_SWIPE_THRESHOLD_PX = 84f

/**
 * 全屏沉浸放映模式（Story Stage，对齐 Web `.trip-map-stage` 与 iOS `storyStageOverlay`）：
 * - 顶部排版滚动时钟 + 空间品牌胶囊；
 * - 中下部扇形封面拼图 / 交替微倾拍立得卡片 / 回顾总结卡（上方完整留出动态路线地图）；
 * - 底部自动淡出的悬浮玻璃控制坞与隐藏每日开篇页的分段进度条。
 */
@Composable
internal fun PlaybackStageOverlay(
    state: TripPlaybackUiState,
    slideProgressProvider: () -> Float,
    tripAccent: Color,
    supports3DFlyover: Boolean,
    actions: PlaybackUiActions,
    onOpenLightbox: (List<MediaDTO>, Int) -> Unit,
    modifier: Modifier = Modifier,
    onBottomInsetMeasured: (Float) -> Unit = {},
) {
    val background = MaterialTheme.colorScheme.background
    val density = LocalDensity.current
    val locale = currentPlatformLocale()
    var controlsVisible by remember { mutableStateOf(true) }
    var wakeSignal by remember { mutableIntStateOf(0) }
    var dragAccumulated by remember { mutableFloatStateOf(0f) }
    var cardHeightDp by remember { mutableFloatStateOf(0f) }
    var dockHeightDp by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(state.currentStop != null, cardHeightDp, dockHeightDp) {
        val measured = if (state.currentStop != null) {
            if (cardHeightDp > 0f || dockHeightDp > 0f) cardHeightDp + 20f + dockHeightDp else 0f
        } else {
            dockHeightDp
        }
        if (measured > 0f) {
            onBottomInsetMeasured(measured)
        }
    }

    fun wakeControls() {
        controlsVisible = true
        wakeSignal += 1
    }

    LaunchedEffect(wakeSignal, state.isPlaying) {
        if (!state.isPlaying) {
            controlsVisible = true
            return@LaunchedEffect
        }
        delay(STAGE_CONTROLS_IDLE_MS.milliseconds)
        controlsVisible = false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("playback.stageOverlay"),
    ) {
        // 顶部与底部暖纸/炭墨渐变衬底（不拦截触摸）
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                background.copy(alpha = 0.88f),
                                background.copy(alpha = 0.35f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, background.copy(alpha = 0.75f)),
                        ),
                    ),
            )
        }

        // 全屏点击唤醒/隐藏控制栏 + 左右滑动切页
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(state.isPlaying) {
                    detectTapGestures {
                        if (controlsVisible && state.isPlaying) {
                            controlsVisible = false
                        } else {
                            wakeControls()
                        }
                    }
                }
                .pointerInput(state.slideIndex, state.slides.size) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccumulated = 0f },
                        onHorizontalDrag = { _, dragAmount -> dragAccumulated += dragAmount },
                        onDragEnd = {
                            if (dragAccumulated < -STAGE_SWIPE_THRESHOLD_PX) {
                                wakeControls()
                                actions.onNextSlide()
                            } else if (dragAccumulated > STAGE_SWIPE_THRESHOLD_PX) {
                                wakeControls()
                                actions.onPreviousSlide()
                            }
                            dragAccumulated = 0f
                        },
                        onDragCancel = { dragAccumulated = 0f },
                    )
                },
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            // 顶部滚动大字时钟 + 空间品牌胶囊
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                state.currentClock?.let { clock ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.playback_day_label, clock.day),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.6.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                        )
                        Text(
                            text = formatClockDateTime(clock, locale),
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontFeatureSettings = "tnum",
                            ),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } ?: Spacer(Modifier.weight(1f))

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.8f)),
                    tonalElevation = 0.dp,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        BrandIcon(size = 16.dp, style = BrandIconStyle.Mark)
                        Text(
                            text = state.spaceName,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (state.currentStop != null) {
                Spacer(Modifier.weight(1.35f))
            } else {
                Spacer(Modifier.weight(1f))
            }

            // 中下部主放映卡片
            AnimatedContent(
                targetState = state.currentSlide,
                transitionSpec = {
                    (fadeIn() + scaleIn(initialScale = 0.94f) + slideInVertically { it / 6 }) togetherWith
                        (fadeOut() + scaleOut(targetScale = 0.96f) + slideOutVertically { -it / 8 })
                },
                contentKey = { it?.id ?: "stage-none" },
                label = "playbackStageCard",
                modifier = Modifier
                    .onSizeChanged { size ->
                        cardHeightDp = with(density) { size.height.toDp().value }
                    }
                    .padding(horizontal = 22.dp),
            ) { slide ->
                when (slide) {
                    PlaybackSlide.Intro -> StageIntroCard(state = state)

                    is PlaybackSlide.Stop -> {
                        val stop = state.stops.getOrNull(slide.stopIndex)
                        if (stop != null) {
                            StagePolaroidCard(
                                stop = stop,
                                stopIdx = slide.stopIndex,
                                photoIndex = state.photoIndex,
                                tripAccent = tripAccent,
                                onOpenLightbox = onOpenLightbox,
                            )
                        }
                    }

                    PlaybackSlide.Summary -> StageSummaryCard(
                        state = state,
                        tripAccent = tripAccent,
                        onReplay = actions.onReplay,
                        onBackToCard = { actions.onSetStagePresentation(false) },
                    )

                    is PlaybackSlide.Day, null -> Unit
                }
            }

            if (state.currentStop != null) {
                Spacer(Modifier.height(20.dp))
            } else {
                Spacer(Modifier.weight(1f))
            }

            // 底部自动隐藏玻璃控制坞 + 分段进度条
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        dockHeightDp = with(density) { size.height.toDp().value }
                    }
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
            ) {
                AnimatedVisibility(
                    visible = controlsVisible || !state.isPlaying,
                    enter = fadeIn() + slideInVertically { it / 2 },
                    exit = fadeOut() + slideOutVertically { it / 2 },
                ) {
                    StageControlsDock(
                        state = state,
                        tripAccent = tripAccent,
                        supports3DFlyover = supports3DFlyover,
                        onWake = ::wakeControls,
                        actions = actions,
                    )
                }

                PlaybackSegmentedProgressBar(
                    state = state,
                    currentSlideProgressProvider = slideProgressProvider,
                    tripAccent = tripAccent,
                    includeDayOpeners = false,
                    barHeight = 3.dp,
                    showsTooltip = true,
                    onJumpToSlide = { idx ->
                        wakeControls()
                        actions.onJumpToSlide(idx, state.isPlaying, false)
                    },
                )
            }
        }
    }
}

@Composable
private fun StageControlsDock(
    state: TripPlaybackUiState,
    tripAccent: Color,
    supports3DFlyover: Boolean,
    onWake: () -> Unit,
    actions: PlaybackUiActions,
) {
    val colors = OurTripsThemeDefaults.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        GlassCircleActionButton(
            icon = Icons.Filled.ChevronLeft,
            contentDescription = stringResource(R.string.playback_prev_stop),
            enabled = state.slideIndex > 0,
            onClick = {
                onWake()
                actions.onPreviousSlide()
            },
        )

        val playDesc = stringResource(if (state.isPlaying) R.string.playback_pause else R.string.playback_play)
        EditorialPrimaryButton(
            onClick = {
                onWake()
                actions.onTogglePlayPause()
            },
            shape = CircleShape,
            height = 38.dp,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier
                .width(46.dp)
                .semantics { contentDescription = playDesc },
        ) {
            Icon(
                imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }

        GlassCircleActionButton(
            icon = Icons.Filled.ChevronRight,
            contentDescription = stringResource(R.string.playback_next_stop),
            enabled = state.slideIndex < state.slides.lastIndex,
            onClick = {
                onWake()
                actions.onNextSlide()
            },
        )

        val speedDesc = stringResource(R.string.playback_speed_cycle)
        Surface(
            onClick = {
                onWake()
                actions.onCycleSpeed()
            },
            shape = CircleShape,
            color = colors.glass,
            border = BorderStroke(1.dp, colors.glassBorder),
            shadowElevation = 8.dp,
            tonalElevation = 0.dp,
            modifier = Modifier
                .height(38.dp)
                .widthIn(min = 40.dp)
                .semantics { contentDescription = speedDesc },
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 8.dp),
            ) {
                Text(
                    text = state.speedLabel,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
        }

        if (supports3DFlyover) {
            GlassCircleActionButton(
                icon = if (state.isFlyover) Icons.Filled.Landscape else Icons.Outlined.Landscape,
                contentDescription = stringResource(R.string.playback_flyover),
                tint = if (state.isFlyover) tripAccent else MaterialTheme.colorScheme.onSurface,
                onClick = {
                    onWake()
                    actions.onToggleFlyover()
                },
            )
        }

        GlassCircleActionButton(
            icon = Icons.Filled.Close,
            contentDescription = stringResource(R.string.playback_stage_exit),
            onClick = { actions.onSetStagePresentation(false) },
            modifier = Modifier.testTag("playback.exitStageButton"),
        )
    }
}

@Composable
private fun StageIntroCard(state: TripPlaybackUiState) {
    val locale = currentPlatformLocale()
    val covers = state.covers.take(3)
    val range = DateText.formatDateRange(state.trip.startDate, state.trip.endDate, locale = locale)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 18.dp,
        tonalElevation = 0.dp,
        modifier = Modifier.widthIn(max = 330.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 26.dp),
        ) {
            Text(
                text = state.trip.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.playback_intro_meta, range, state.trip.dayCount, state.stops.size),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (covers.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy((-14).dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    covers.forEachIndexed { idx, media ->
                        val angle = when (idx) {
                            0 -> -6f
                            2 -> 6f
                            else -> 0f
                        }
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 8.dp,
                            tonalElevation = 0.dp,
                            modifier = Modifier
                                .zIndex(if (idx == 1) 2f else 1f)
                                .rotate(angle),
                        ) {
                            AuthenticatedMediaImage(
                                path = media.thumbUrl,
                                mimeTypeHint = media.mimeType,
                                contentScale = ContentScale.Crop,
                                showsPlaceholderChrome = false,
                                maxDecodePx = 384,
                                modifier = Modifier
                                    .padding(3.5.dp)
                                    .size(78.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StagePolaroidCard(
    stop: PlaybackStop,
    stopIdx: Int,
    photoIndex: Int,
    tripAccent: Color,
    onOpenLightbox: (List<MediaDTO>, Int) -> Unit,
) {
    val images = stop.images
    val safeIdx = if (images.isEmpty()) 0 else photoIndex.coerceIn(0, images.lastIndex)
    val tilt = if (stopIdx % 2 == 0) -1.8f else 1.8f

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 18.dp,
        tonalElevation = 0.dp,
        modifier = Modifier
            .widthIn(max = 318.dp)
            .rotate(tilt)
            .testTag("playback.stagePolaroidCard"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(11.dp),
        ) {
            if (images.isNotEmpty()) {
                val activeMedia = images[safeIdx]
                Crossfade(
                    targetState = activeMedia,
                    label = "stagePolaroidPhoto",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenLightbox(images, safeIdx) },
                ) { media ->
                    AuthenticatedMediaImage(
                        path = media.url,
                        fallbackPath = media.thumbUrl,
                        mimeTypeHint = media.mimeType,
                        contentScale = ContentScale.Crop,
                        maxDecodePx = 1280,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Place,
                        contentDescription = null,
                        tint = tripAccent,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stop.shortPlaceName ?: stringResource(R.string.playback_en_route),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (images.size > 1) {
                        Text(
                            text = "${safeIdx + 1}/${images.size}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }

                if (stop.moment.text.isNotEmpty()) {
                    Text(
                        text = stop.moment.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun StageSummaryCard(
    state: TripPlaybackUiState,
    tripAccent: Color,
    onReplay: () -> Unit,
    onBackToCard: () -> Unit,
) {
    val colors = OurTripsThemeDefaults.colors
    val rows = remember(state.summaryStats) { state.summaryStats.chunked(2) }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 18.dp,
        tonalElevation = 0.dp,
        modifier = Modifier.widthIn(max = 336.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 24.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.playback_summary_eyebrow),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = tripAccent,
                )
                Text(
                    text = state.trip.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (row in rows) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        for (stat in row) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.inlineFill)
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                            ) {
                                Text(
                                    text = stat.value,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                                Text(
                                    text = playbackStatLabel(stat.kind),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (row.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                EditorialPrimaryButton(
                    onClick = onReplay,
                    shape = CircleShape,
                    height = 38.dp,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Replay,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.playback_replay_full),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                EditorialSecondaryButton(
                    onClick = onBackToCard,
                    shape = CircleShape,
                    height = 38.dp,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.playback_stage_back_to_card),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}
