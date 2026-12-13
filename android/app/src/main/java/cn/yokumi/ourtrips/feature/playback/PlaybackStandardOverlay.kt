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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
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
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier.weight(1f),
        ) {
            Surface(
                shape = CircleShape,
                color = colors.glass,
                border = BorderStroke(1.dp, colors.glassBorder),
                shadowElevation = 8.dp,
                tonalElevation = 0.dp,
                modifier = Modifier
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
        }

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
                                onOpenLightbox = onOpenLightbox,
                                onOpenCalendarDate = onOpenCalendarDate,
                            )
                        }
                    }

                    PlaybackSlide.Summary -> SummarySlideContent(
                        state = state,
                        tripAccent = tripAccent,
                        onReplay = actions.onReplay,
                        onExportVideo = actions.onExportVideo,
                    )

                    null -> Unit
                }
            }

            HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline)

            FooterControlDock(
                state = state,
                supports3DFlyover = supports3DFlyover,
                actions = actions,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}
