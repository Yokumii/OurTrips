package cn.yokumi.ourtrips.feature.playback

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.EditorialPrimaryButton
import cn.yokumi.ourtrips.core.designsystem.EditorialSecondaryButton
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaImage
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.text.DateText

@Composable
internal fun StageIntroCard(state: TripPlaybackUiState) {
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
internal fun StagePolaroidCard(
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
internal fun StageSummaryCard(
    state: TripPlaybackUiState,
    tripAccent: Color,
    onReplay: () -> Unit,
    onBackToCard: () -> Unit,
    onExportVideo: () -> Unit = {},
) {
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

            PlaybackSummaryStatsGrid(
                stats = state.summaryStats,
                columns = 2,
                compact = false,
            )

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

            EditorialSecondaryButton(
                onClick = onExportVideo,
                shape = CircleShape,
                height = 38.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Filled.Movie,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = stringResource(R.string.video_export_entry),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
