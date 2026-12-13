package cn.yokumi.ourtrips.feature.playback

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.outlined.Landscape
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.EditorialDropdownMenu
import cn.yokumi.ourtrips.core.designsystem.EditorialPrimaryButton

@Composable
internal fun CollapsedMiniBar(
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
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { actions.onSetCardCollapsed(false) }
                        .padding(vertical = 6.dp),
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

                Row(verticalAlignment = Alignment.CenterVertically) {
                    val prevEnabled = state.slideIndex > 0
                    val prevDesc = stringResource(R.string.playback_prev_stop)
                    CompactCircleTouchButton(
                        visualSize = 32.dp,
                        contentDescription = prevDesc,
                        enabled = prevEnabled,
                        onClick = actions.onPreviousSlide,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ChevronLeft,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(16.dp),
                        )
                    }

                    val playDesc = stringResource(
                        if (state.isPlaying) R.string.playback_pause else R.string.playback_play,
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .semantics { contentDescription = playDesc }
                            .clickable(role = Role.Button, onClick = actions.onTogglePlayPause),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            tonalElevation = 0.dp,
                            modifier = Modifier
                                .width(36.dp)
                                .height(32.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }

                    val nextEnabled = state.slideIndex < state.slides.lastIndex
                    val nextDesc = stringResource(R.string.playback_next_stop)
                    CompactCircleTouchButton(
                        visualSize = 32.dp,
                        contentDescription = nextDesc,
                        enabled = nextEnabled,
                        onClick = actions.onNextSlide,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun FooterControlDock(
    state: TripPlaybackUiState,
    supports3DFlyover: Boolean,
    actions: PlaybackUiActions,
    modifier: Modifier = Modifier,
) {
    var prevMenuExpanded by remember { mutableStateOf(false) }
    var nextMenuExpanded by remember { mutableStateOf(false) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth(),
    ) {
        // 左侧播放传输按钮组（上一站 / 播放暂停 / 下一站，长按上/下一站展开按天与首尾跳转菜单）
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                val prevEnabled = state.slideIndex > 0
                val prevDesc = stringResource(R.string.playback_prev_stop)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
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
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        tonalElevation = 0.dp,
                        modifier = Modifier
                            .size(34.dp)
                            .alpha(if (prevEnabled) 1f else 0.45f),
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
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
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
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        tonalElevation = 0.dp,
                        modifier = Modifier
                            .size(34.dp)
                            .alpha(if (nextEnabled) 1f else 0.45f),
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            val speedDesc = stringResource(R.string.playback_speed_cycle)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(44.dp)
                    .widthIn(min = 44.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = speedDesc }
                    .clickable(role = Role.Button, onClick = actions.onCycleSpeed)
                    .testTag("playback.speedButton"),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .height(32.dp)
                        .widthIn(min = 38.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 9.dp),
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
                val flyoverDesc = stringResource(R.string.playback_flyover)
                val scheme = MaterialTheme.colorScheme
                val bgColor = if (state.isFlyover) scheme.primary else scheme.surface
                val fgColor = if (state.isFlyover) scheme.onPrimary else scheme.onSurface
                val borderColor = if (state.isFlyover) scheme.primary else scheme.outline
                CompactCircleTouchButton(
                    visualSize = 32.dp,
                    contentDescription = flyoverDesc,
                    containerColor = bgColor,
                    borderColor = borderColor,
                    onClick = actions.onToggleFlyover,
                    modifier = Modifier.testTag("playback.flyoverButton"),
                ) {
                    Icon(
                        imageVector = if (state.isFlyover) Icons.Filled.Landscape else Icons.Outlined.Landscape,
                        contentDescription = null,
                        tint = fgColor,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            val exportDesc = stringResource(R.string.video_export_entry)
            CompactCircleTouchButton(
                visualSize = 32.dp,
                contentDescription = exportDesc,
                onClick = actions.onExportVideo,
                modifier = Modifier.testTag("playback.exportVideoButton"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Movie,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp),
                )
            }

            val stageDesc = stringResource(R.string.playback_stage_enter)
            CompactCircleTouchButton(
                visualSize = 32.dp,
                contentDescription = stageDesc,
                onClick = { actions.onSetStagePresentation(true) },
                modifier = Modifier.testTag("playback.stageButton"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Slideshow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/** 保持精致视觉圆钮尺寸的同时，在外层补齐 44dp 最小触控热区。 */
@Composable
private fun CompactCircleTouchButton(
    visualSize: Dp,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outline,
    content: @Composable () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .semantics { this.contentDescription = contentDescription }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = 0.dp,
            modifier = Modifier
                .size(visualSize)
                .alpha(if (enabled) 1f else 0.45f),
        ) {
            Box(contentAlignment = Alignment.Center) {
                content()
            }
        }
    }
}
