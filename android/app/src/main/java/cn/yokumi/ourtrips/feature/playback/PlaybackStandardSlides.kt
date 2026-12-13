package cn.yokumi.ourtrips.feature.playback

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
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
import cn.yokumi.ourtrips.core.designsystem.EditorialPrimaryButton
import cn.yokumi.ourtrips.core.designsystem.EditorialSecondaryButton
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaImage
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.text.DateText
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
internal fun IntroSlideContent(state: TripPlaybackUiState, tripAccent: Color) {
    val locale = currentPlatformLocale()
    val range = DateText.formatDateRange(state.trip.startDate, state.trip.endDate, locale = locale)
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .background(tripAccent, CircleShape),
                )
                Text(
                    text = stringResource(R.string.playback_eyebrow),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            Text(
                text = state.trip.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.playback_intro_meta, range, state.trip.dayCount, state.stops.size),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val covers = state.covers.take(3)
        if (covers.isNotEmpty()) {
            PlaybackCoverMosaic(media = covers)
        }
    }
}

@Composable
internal fun DayOpenerSlideContent(slide: PlaybackSlide.Day, tripAccent: Color) {
    val colors = OurTripsThemeDefaults.colors
    val locale = currentPlatformLocale()
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Text(
            text = stringResource(R.string.playback_day_label, slide.day),
            style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = "tnum",
            ),
            fontWeight = FontWeight.SemiBold,
            color = tripAccent,
            modifier = Modifier
                .background(tripAccent.copy(alpha = 0.12f), CircleShape)
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = DateText.formatDate(slide.dateKey, includeYear = false, locale = locale),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                text = DateText.weekday(slide.dateKey, locale = locale),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (slide.placeNames.isNotEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                slide.placeNames.forEachIndexed { idx, name ->
                    if (idx > 0) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(11.dp),
                        )
                    }
                    Text(
                        text = name,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier
                            .background(colors.inlineFill, CircleShape)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun StopSlideContent(
    stop: PlaybackStop,
    photoIndex: Int,
    isOrganization: Boolean,
    onSelectPhoto: (Int) -> Unit,
    onOpenLightbox: (List<MediaDTO>, Int) -> Unit,
    onOpenCalendarDate: (String) -> Unit,
) {
    val colors = OurTripsThemeDefaults.colors
    val locale = currentPlatformLocale()
    val images = stop.images
    val safePhotoIdx = if (images.isEmpty()) 0 else photoIndex.coerceIn(0, images.lastIndex)

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(1.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stop.placeName ?: stringResource(R.string.playback_en_route),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    val dayText = stringResource(R.string.playback_day_label, stop.day)
                    val dateText = DateText.formatDate(stop.dateKey, includeYear = false, locale = locale)
                    val timeSuffix = stop.time?.let { " $it" }.orEmpty()
                    Text(
                        text = "$dayText · $dateText$timeSuffix",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 1,
                    )
                    if (isOrganization) {
                        Text(
                            text = "· ${stop.moment.authorName}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            val calendarDesc = stringResource(R.string.playback_open_calendar_day)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = calendarDesc }
                    .clickable(role = Role.Button) { onOpenCalendarDate(stop.dateKey) },
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .background(colors.inlineFill, CircleShape),
                ) {
                    Icon(
                        imageVector = Icons.Filled.CalendarMonth,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }

        if (images.isNotEmpty()) {
            val heroHeight = if (images.size > 1) 164.dp else 182.dp
            val heroShape = RoundedCornerShape(13.dp)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroHeight)
                    .clip(heroShape)
                    .border(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), heroShape),
            ) {
                if (images.size == 1) {
                    val onlyMedia = images.first()
                    AuthenticatedMediaImage(
                        path = onlyMedia.url,
                        fallbackPath = onlyMedia.thumbUrl,
                        mimeTypeHint = onlyMedia.mimeType,
                        contentScale = ContentScale.Crop,
                        maxDecodePx = 1280,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { onOpenLightbox(images, 0) },
                    )
                } else {
                    key(stop.id, images.size) {
                        val pagerState = rememberPagerState(initialPage = safePhotoIdx) { images.size }
                        val latestPhotoIdx by rememberUpdatedState(safePhotoIdx)
                        val latestOnSelectPhoto by rememberUpdatedState(onSelectPhoto)

                        LaunchedEffect(safePhotoIdx) {
                            if (pagerState.currentPage != safePhotoIdx && !pagerState.isScrollInProgress) {
                                pagerState.animateScrollToPage(safePhotoIdx)
                            }
                        }
                        LaunchedEffect(pagerState) {
                            snapshotFlow { pagerState.settledPage }
                                .distinctUntilChanged()
                                .collect { page ->
                                    if (page != latestPhotoIdx) {
                                        latestOnSelectPhoto(page)
                                    }
                                }
                        }

                        HorizontalPager(
                            state = pagerState,
                            key = { page -> images[page].id },
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                            val media = images[page]
                            AuthenticatedMediaImage(
                                path = media.url,
                                fallbackPath = media.thumbUrl,
                                mimeTypeHint = media.mimeType,
                                contentScale = ContentScale.Crop,
                                maxDecodePx = 1280,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clickable { onOpenLightbox(images, page) },
                            )
                        }
                    }

                    Text(
                        text = "${safePhotoIdx + 1} / ${images.size}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum",
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }

            if (images.size > 1) {
                val thumbRowState = rememberLazyListState()
                LaunchedEffect(safePhotoIdx) {
                    thumbRowState.animateScrollToItem(safePhotoIdx)
                }
                LazyRow(
                    state = thumbRowState,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    itemsIndexed(items = images, key = { _, media -> media.id }) { idx, media ->
                        val isSelected = idx == safePhotoIdx
                        val thumbShape = RoundedCornerShape(7.dp)
                        val thumbDesc = stringResource(R.string.playback_photo_thumbnail_cd, idx + 1)
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(thumbShape)
                                .alpha(if (isSelected) 1f else 0.52f)
                                .then(
                                    if (isSelected) {
                                        Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, thumbShape)
                                    } else {
                                        Modifier
                                    },
                                )
                                .semantics { contentDescription = thumbDesc }
                                .clickable(role = Role.Button) { onSelectPhoto(idx) },
                        ) {
                            AuthenticatedMediaImage(
                                path = media.thumbUrl,
                                mimeTypeHint = media.mimeType,
                                contentScale = ContentScale.Crop,
                                showsPlaceholderChrome = false,
                                maxDecodePx = 384,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }

        if (stop.moment.text.isNotEmpty()) {
            val isLong =
                stop.moment.text.length > (if (images.isEmpty()) 120 else 54) || stop.moment.text.contains("\n")
            if (isLong) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = if (images.isEmpty()) 112.dp else 64.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = stop.moment.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    text = stop.moment.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        stop.moment.cost?.let { cost ->
            PlaybackStopCostRow(cost = cost)
        }
    }
}

@Composable
internal fun SummarySlideContent(
    state: TripPlaybackUiState,
    tripAccent: Color,
    onReplay: () -> Unit,
    onExportVideo: () -> Unit = {},
) {
    val stats = state.summaryStats
    val columns = if (stats.size <= 4) 2 else 3

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(R.string.playback_summary_eyebrow),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = tripAccent,
                    maxLines = 1,
                )
                Text(
                    text = state.trip.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EditorialSecondaryButton(
                    onClick = onExportVideo,
                    shape = CircleShape,
                    height = 34.dp,
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.testTag("playback.summaryExportVideoButton"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Movie,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.video_export_entry),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }

                EditorialPrimaryButton(
                    onClick = onReplay,
                    shape = CircleShape,
                    height = 34.dp,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.testTag("playback.replayButton"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Replay,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.playback_replay_full),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }

        PlaybackSummaryStatsGrid(
            stats = stats,
            columns = columns,
            compact = true,
        )

        val covers = state.covers.take(3)
        if (covers.isNotEmpty()) {
            PlaybackCoverMosaic(media = covers)
        }
    }
}
