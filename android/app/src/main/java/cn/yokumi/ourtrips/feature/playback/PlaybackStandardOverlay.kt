package cn.yokumi.ourtrips.feature.playback

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.outlined.Landscape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.EditorialDropdownMenu
import cn.yokumi.ourtrips.core.designsystem.EditorialPrimaryButton
import cn.yokumi.ourtrips.core.designsystem.EditorialSecondaryButton
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.ui.RouteModeUi

/**
 * 标准卡片模式逐站回放覆盖层（对齐 iOS `standardPlaybackOverlay`）：
 * 顶部实时时钟玻璃胶囊 + 折叠/退出圆钮；底部可折叠暖纸编辑风故事卡与控制坞。
 */
@Composable
internal fun PlaybackStandardOverlay(
    state: TripPlaybackUiState,
    slideProgressProvider: () -> Float,
    tripAccent: Color,
    supports3DFlyover: Boolean,
    actions: PlaybackUiActions,
    onOpenLightbox: (List<MediaDTO>, Int) -> Unit,
    onOpenCalendarDate: (String) -> Unit,
    modifier: Modifier = Modifier,
    onBottomInsetMeasured: (Float) -> Unit = {},
) {
    val density = LocalDensity.current
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(start = 14.dp, end = 14.dp, top = 8.dp),
    ) {
        StandardTopBar(
            state = state,
            tripAccent = tripAccent,
            onToggleCollapse = { actions.onSetCardCollapsed(!state.isCardCollapsed) },
            onClose = actions.onClose,
        )

        Spacer(Modifier.weight(1f))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { size ->
                    if (size.height > 0) {
                        onBottomInsetMeasured(with(density) { size.height.toDp().value })
                    }
                }
                .navigationBarsPadding()
                .padding(bottom = 8.dp),
        ) {
            AnimatedContent(
                targetState = state.isCardCollapsed,
                transitionSpec = {
                    (slideInVertically { it / 2 } + fadeIn()) togetherWith
                        (slideOutVertically { it / 2 } + fadeOut())
                },
                label = "playbackCardCollapse",
            ) { collapsed ->
                if (collapsed) {
                    CollapsedMiniBar(
                        state = state,
                        slideProgressProvider = slideProgressProvider,
                        tripAccent = tripAccent,
                        actions = actions,
                    )
                } else {
                    EditorialPlaybackCard(
                        state = state,
                        slideProgressProvider = slideProgressProvider,
                        tripAccent = tripAccent,
                        supports3DFlyover = supports3DFlyover,
                        actions = actions,
                        onOpenLightbox = onOpenLightbox,
                        onOpenCalendarDate = onOpenCalendarDate,
                    )
                }
            }
        }
    }
}

@Composable
private fun StandardTopBar(
    state: TripPlaybackUiState,
    tripAccent: Color,
    onToggleCollapse: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = OurTripsThemeDefaults.colors
    val locale = currentPlatformLocale()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Surface(
            shape = CircleShape,
            color = colors.glass,
            border = BorderStroke(1.dp, colors.glassBorder),
            shadowElevation = 8.dp,
            tonalElevation = 0.dp,
            modifier = Modifier
                .weight(1f, fill = false)
                .height(38.dp)
                .testTag("playback.liveClockPill"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.padding(start = 6.dp, end = 12.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(24.dp)
                        .background(tripAccent.copy(alpha = 0.18f), CircleShape),
                ) {
                    Icon(
                        imageVector = RouteModeUi.iconFor(state.activeMode),
                        contentDescription = null,
                        tint = tripAccent,
                        modifier = Modifier.size(13.dp),
                    )
                }

                val clock = state.currentClock
                if (clock != null) {
                    Text(
                        text = stringResource(R.string.playback_day_label, clock.day),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum",
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Text(
                        text = formatClockDateTime(clock, locale),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                } else {
                    Text(
                        text = state.trip.title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val currentStop = state.currentStop
                if (currentStop != null) {
                    Box(
                        modifier = Modifier
                            .size(3.dp)
                            .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f), CircleShape),
                    )
                    Text(
                        text = currentStop.shortPlaceName ?: stringResource(R.string.playback_en_route),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }

        Spacer(Modifier.weight(1f))

        GlassCircleActionButton(
            icon = if (state.isCardCollapsed) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = stringResource(
                if (state.isCardCollapsed) R.string.playback_expand_card else R.string.playback_collapse_card,
            ),
            onClick = onToggleCollapse,
            modifier = Modifier.testTag("playback.collapseButton"),
        )

        GlassCircleActionButton(
            icon = Icons.Filled.Close,
            contentDescription = stringResource(R.string.playback_close),
            onClick = onClose,
            modifier = Modifier.testTag("playback.closeButton"),
        )
    }
}

@Composable
private fun CollapsedMiniBar(
    state: TripPlaybackUiState,
    slideProgressProvider: () -> Float,
    tripAccent: Color,
    actions: PlaybackUiActions,
) {
    val locale = currentPlatformLocale()
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 14.dp,
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("playback.miniBar"),
    ) {
        Column {
            PlaybackSegmentedProgressBar(
                state = state,
                currentSlideProgressProvider = slideProgressProvider,
                tripAccent = tripAccent,
                includeDayOpeners = true,
                barHeight = 2.5.dp,
                showsTooltip = false,
                onJumpToSlide = { idx -> actions.onJumpToSlide(idx, state.isPlaying, false) },
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { actions.onSetCardCollapsed(false) },
                ) {
                    Text(
                        text = state.trip.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    state.currentSlide?.let { slide ->
                        Text(
                            text = playbackSlideLabel(slide, state.stops, locale),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EditorialSecondaryButton(
                        onClick = actions.onPreviousSlide,
                        enabled = state.slideIndex > 0,
                        shape = CircleShape,
                        height = 32.dp,
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.width(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ChevronLeft,
                            contentDescription = stringResource(R.string.playback_prev_stop),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    EditorialPrimaryButton(
                        onClick = actions.onTogglePlayPause,
                        shape = CircleShape,
                        height = 32.dp,
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.width(36.dp),
                    ) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = stringResource(
                                if (state.isPlaying) R.string.playback_pause else R.string.playback_play,
                            ),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    EditorialSecondaryButton(
                        onClick = actions.onNextSlide,
                        enabled = state.slideIndex < state.slides.lastIndex,
                        shape = CircleShape,
                        height = 32.dp,
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.width(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = stringResource(R.string.playback_next_stop),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorialPlaybackCard(
    state: TripPlaybackUiState,
    slideProgressProvider: () -> Float,
    tripAccent: Color,
    supports3DFlyover: Boolean,
    actions: PlaybackUiActions,
    onOpenLightbox: (List<MediaDTO>, Int) -> Unit,
    onOpenCalendarDate: (String) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 18.dp,
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("playback.card"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            PlaybackSegmentedProgressBar(
                state = state,
                currentSlideProgressProvider = slideProgressProvider,
                tripAccent = tripAccent,
                includeDayOpeners = true,
                barHeight = 3.dp,
                showsTooltip = true,
                onJumpToSlide = { idx -> actions.onJumpToSlide(idx, state.isPlaying, false) },
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 4.dp),
            )

            AnimatedContent(
                targetState = state.currentSlide,
                transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.985f)) togetherWith fadeOut() },
                contentKey = { it?.id ?: "none" },
                label = "playbackSlideBody",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
            ) { slide ->
                when (slide) {
                    PlaybackSlide.Intro -> IntroSlideContent(state = state, tripAccent = tripAccent)

                    is PlaybackSlide.Day -> DayOpenerSlideContent(
                        slide = slide,
                        tripAccent = tripAccent,
                    )

                    is PlaybackSlide.Stop -> {
                        val stop = state.stops.getOrNull(slide.stopIndex)
                        if (stop != null) {
                            StopSlideContent(
                                stop = stop,
                                photoIndex = state.photoIndex,
                                isOrganization = state.isOrganization,
                                onSelectPhoto = actions.onSelectPhoto,
                                onStepPhoto = actions.onStepPhoto,
                                onOpenLightbox = onOpenLightbox,
                                onOpenCalendarDate = onOpenCalendarDate,
                            )
                        }
                    }

                    PlaybackSlide.Summary -> SummarySlideContent(
                        state = state,
                        tripAccent = tripAccent,
                        onReplay = actions.onReplay,
                    )

                    null -> Unit
                }
            }

            HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline)

            FooterControlDock(
                state = state,
                supports3DFlyover = supports3DFlyover,
                actions = actions,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun FooterControlDock(
    state: TripPlaybackUiState,
    supports3DFlyover: Boolean,
    actions: PlaybackUiActions,
    modifier: Modifier = Modifier,
) {
    var prevMenuExpanded by remember { mutableStateOf(false) }
    var nextMenuExpanded by remember { mutableStateOf(false) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        // 左侧播放传输按钮组（上一站 / 播放暂停 / 下一站，长按上/下一站展开按天与首尾跳转菜单）
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box {
                val prevEnabled = state.slideIndex > 0
                val prevDesc = stringResource(R.string.playback_prev_stop)
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .size(34.dp)
                        .alpha(if (prevEnabled) 1f else 0.45f)
                        .clip(CircleShape)
                        .semantics { contentDescription = prevDesc }
                        .combinedClickable(
                            enabled = prevEnabled,
                            role = Role.Button,
                            onClick = actions.onPreviousSlide,
                            onLongClick = { prevMenuExpanded = true },
                        )
                        .testTag("playback.prevButton"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.ChevronLeft,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                EditorialDropdownMenu(
                    expanded = prevMenuExpanded,
                    onDismissRequest = { prevMenuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.playback_prev_day)) },
                        onClick = {
                            prevMenuExpanded = false
                            actions.onStepDay(-1)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.playback_jump_start)) },
                        onClick = {
                            prevMenuExpanded = false
                            actions.onJumpToSlide(0, state.isPlaying, false)
                        },
                    )
                }
            }

            EditorialPrimaryButton(
                onClick = actions.onTogglePlayPause,
                shape = CircleShape,
                height = 34.dp,
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier.testTag("playback.playPauseButton"),
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(4.dp))
                val labelRes = when {
                    state.isPlaying -> R.string.playback_pause
                    state.slideIndex >= state.slides.lastIndex -> R.string.playback_replay
                    else -> R.string.playback_play
                }
                Text(
                    text = stringResource(labelRes),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }

            Box {
                val nextEnabled = state.slideIndex < state.slides.lastIndex
                val nextDesc = stringResource(R.string.playback_next_stop)
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .size(34.dp)
                        .alpha(if (nextEnabled) 1f else 0.45f)
                        .clip(CircleShape)
                        .semantics { contentDescription = nextDesc }
                        .combinedClickable(
                            enabled = nextEnabled,
                            role = Role.Button,
                            onClick = actions.onNextSlide,
                            onLongClick = { nextMenuExpanded = true },
                        )
                        .testTag("playback.nextButton"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                EditorialDropdownMenu(
                    expanded = nextMenuExpanded,
                    onDismissRequest = { nextMenuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.playback_next_day)) },
                        onClick = {
                            nextMenuExpanded = false
                            actions.onStepDay(1)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.playback_jump_summary)) },
                        onClick = {
                            nextMenuExpanded = false
                            actions.onJumpToSlide(state.slides.lastIndex, false, false)
                        },
                    )
                }
            }
        }

        Spacer(Modifier.weight(1f))

        // 右侧体验按钮组：倍速 + 3D 飞越视角（仅 Mapbox Standard 3D 可见）+ 沉浸放映
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            val speedDesc = stringResource(R.string.playback_speed_cycle)
            EditorialSecondaryButton(
                onClick = actions.onCycleSpeed,
                shape = CircleShape,
                height = 32.dp,
                contentPadding = PaddingValues(horizontal = 9.dp),
                modifier = Modifier
                    .widthIn(min = 38.dp)
                    .semantics { contentDescription = speedDesc }
                    .testTag("playback.speedButton"),
            ) {
                Text(
                    text = state.speedLabel,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                    ),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }

            if (supports3DFlyover) {
                val flyoverDesc = stringResource(R.string.playback_flyover)
                val scheme = MaterialTheme.colorScheme
                val bgColor = if (state.isFlyover) scheme.primary else scheme.surface
                val fgColor = if (state.isFlyover) scheme.onPrimary else scheme.onSurface
                val borderColor = if (state.isFlyover) scheme.primary else scheme.outline
                Surface(
                    onClick = actions.onToggleFlyover,
                    shape = CircleShape,
                    color = bgColor,
                    border = BorderStroke(1.dp, borderColor),
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .size(32.dp)
                        .semantics { contentDescription = flyoverDesc }
                        .testTag("playback.flyoverButton"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (state.isFlyover) Icons.Filled.Landscape else Icons.Outlined.Landscape,
                            contentDescription = null,
                            tint = fgColor,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            val stageDesc = stringResource(R.string.playback_stage_enter)
            EditorialSecondaryButton(
                onClick = { actions.onSetStagePresentation(true) },
                shape = CircleShape,
                height = 32.dp,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier
                    .width(32.dp)
                    .semantics { contentDescription = stageDesc }
                    .testTag("playback.stageButton"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Slideshow,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
internal fun GlassCircleActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    val colors = OurTripsThemeDefaults.colors
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = colors.glass,
        border = BorderStroke(1.dp, colors.glassBorder),
        shadowElevation = 8.dp,
        tonalElevation = 0.dp,
        modifier = modifier
            .size(38.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .semantics { this.contentDescription = contentDescription },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}
