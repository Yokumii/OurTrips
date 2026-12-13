package cn.yokumi.ourtrips.feature.playback

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.BrandIcon
import cn.yokumi.ourtrips.core.designsystem.BrandIconStyle
import cn.yokumi.ourtrips.core.designsystem.EditorialPrimaryButton
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.model.MediaDTO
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
    val latestIsPlaying by rememberUpdatedState(state.isPlaying)
    val latestActions by rememberUpdatedState(actions)
    var controlsVisible by remember { mutableStateOf(true) }
    var wakeSignal by remember { mutableIntStateOf(0) }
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

    // 仅挂载于下半屏卡片与底部控制区，完整保留上半屏底层地图的拖拽与缩放交互；
    // 使用稳定 key `Unit` 配合 `rememberUpdatedState`，避免切页或暂停时重建手势协程。
    val stageGestureModifier = Modifier
        .pointerInput(Unit) {
            detectTapGestures {
                if (controlsVisible && latestIsPlaying) {
                    controlsVisible = false
                } else {
                    wakeControls()
                }
            }
        }
        .pointerInput(Unit) {
            var dragAccumulated = 0f
            detectHorizontalDragGestures(
                onDragStart = { dragAccumulated = 0f },
                onHorizontalDrag = { _, dragAmount -> dragAccumulated += dragAmount },
                onDragEnd = {
                    if (dragAccumulated < -STAGE_SWIPE_THRESHOLD_PX) {
                        wakeControls()
                        latestActions.onNextSlide()
                    } else if (dragAccumulated > STAGE_SWIPE_THRESHOLD_PX) {
                        wakeControls()
                        latestActions.onPreviousSlide()
                    }
                    dragAccumulated = 0f
                },
                onDragCancel = { dragAccumulated = 0f },
            )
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

            // 中下部主放映卡片（仅下半屏响应点击唤醒/隐藏控制栏与左右滑切页）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(stageGestureModifier)
                    .padding(bottom = if (state.currentStop != null) 20.dp else 0.dp),
            ) {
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
                            onExportVideo = actions.onExportVideo,
                        )

                        is PlaybackSlide.Day, null -> Unit
                    }
                }
            }

            if (state.currentStop == null) {
                Spacer(Modifier.weight(1f))
            }

            // 底部自动隐藏玻璃控制坞 + 分段进度条
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(stageGestureModifier)
                    .onSizeChanged { size ->
                        dockHeightDp = with(density) { size.height.toDp().value }
                    }
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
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
        horizontalArrangement = Arrangement.spacedBy(2.dp),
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
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.height(44.dp),
        ) {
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
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .height(44.dp)
                .widthIn(min = 44.dp)
                .clip(CircleShape)
                .semantics { contentDescription = speedDesc }
                .clickable(role = Role.Button) {
                    onWake()
                    actions.onCycleSpeed()
                },
        ) {
            Surface(
                shape = CircleShape,
                color = colors.glass,
                border = BorderStroke(1.dp, colors.glassBorder),
                shadowElevation = 8.dp,
                tonalElevation = 0.dp,
                modifier = Modifier
                    .height(38.dp)
                    .widthIn(min = 40.dp),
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
            icon = Icons.Filled.Movie,
            contentDescription = stringResource(R.string.video_export_entry),
            onClick = {
                onWake()
                actions.onExportVideo()
            },
            modifier = Modifier.testTag("playback.stageExportVideoButton"),
        )

        GlassCircleActionButton(
            icon = Icons.Filled.Close,
            contentDescription = stringResource(R.string.playback_stage_exit),
            onClick = { actions.onSetStagePresentation(false) },
            modifier = Modifier.testTag("playback.exitStageButton"),
        )
    }
}
