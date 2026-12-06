package cn.yokumi.ourtrips.feature.review

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaImage
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.text.DateText

/**
 * 单年高光时刻（第一条 / 最满的一天 / 最长连续记录 / 最近一条）：
 * 奇数项首卡横排展开，其余 2 列方图网格；支持单图、1–4 拼图、1–7 竖条拼图。
 */
@Composable
internal fun ReviewHighlightsSection(
    items: List<ReviewHighlightItem>,
    onOpenCalendarDate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = modifier.fillMaxWidth()) {
        EditorialSectionHeader(title = stringResource(R.string.review_section_highlights))

        val hasLeadingWide = items.size % 2 == 1
        if (hasLeadingWide) {
            val lead = items.first()
            WideHighlightCard(
                item = lead,
                onClick = { onOpenCalendarDate(lead.dateKey) },
            )
        }
        val gridItems = if (hasLeadingWide) items.drop(1) else items

        if (gridItems.isNotEmpty()) {
            val pairs = gridItems.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                for (pair in pairs) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        for (item in pair) {
                            SquareHighlightCard(
                                item = item,
                                onClick = { onOpenCalendarDate(item.dateKey) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WideHighlightCard(item: ReviewHighlightItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val (kicker, title, dateLabel) = highlightTexts(item)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("review.highlight.${item.id}"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            HighlightArtwork(
                layout = item.layout,
                photos = item.photos,
                modifier = Modifier.size(108.dp),
            )

            Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.weight(1f)) {
                Text(
                    text = kicker,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.tertiary,
                    maxLines = 1,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun SquareHighlightCard(item: ReviewHighlightItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val (kicker, title, dateLabel) = highlightTexts(item)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.testTag("review.highlight.${item.id}"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
        ) {
            HighlightArtwork(
                layout = item.layout,
                photos = item.photos,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
            )

            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = kicker,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.tertiary,
                    maxLines = 1,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun highlightTexts(item: ReviewHighlightItem): Triple<String, String, String> {
    val formattedDate = DateText.formatDate(item.dateKey, locale = LocalLocale.current.platformLocale)
    return when (item.kind) {
        ReviewHighlightKind.FIRST -> Triple(
            stringResource(R.string.review_highlight_first),
            item.textTitle ?: stringResource(R.string.review_highlight_fallback_photo),
            formattedDate,
        )

        ReviewHighlightKind.BUSIEST -> Triple(
            stringResource(R.string.review_highlight_busiest),
            stringResource(R.string.review_highlight_busiest_title, item.count),
            formattedDate,
        )

        ReviewHighlightKind.STREAK -> Triple(
            stringResource(R.string.review_highlight_streak),
            stringResource(R.string.review_highlight_streak_title, item.count),
            stringResource(R.string.review_highlight_streak_date, formattedDate),
        )

        ReviewHighlightKind.LAST -> Triple(
            stringResource(R.string.review_highlight_last),
            item.textTitle ?: stringResource(R.string.review_highlight_fallback_photo),
            formattedDate,
        )
    }
}

@Composable
private fun HighlightArtwork(layout: ReviewHighlightLayout, photos: List<MediaDTO>, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    val baseModifier = modifier
        .clip(shape)
        .let { m ->
            if (photos.isEmpty()) m.border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape) else m
        }

    Box(modifier = baseModifier) {
        if (photos.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Icon(
                    imageVector = Icons.Outlined.FormatQuote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f),
                    modifier = Modifier.size(24.dp),
                )
            }
        } else {
            when (layout) {
                ReviewHighlightLayout.SINGLE -> HighlightTile(photos.first(), Modifier.fillMaxSize())

                ReviewHighlightLayout.GRID -> when (photos.size) {
                    1 -> HighlightTile(photos[0], Modifier.fillMaxSize())

                    2 -> Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        HighlightTile(photos[0], Modifier.weight(1f).fillMaxHeight())
                        HighlightTile(photos[1], Modifier.weight(1f).fillMaxHeight())
                    }

                    3 -> Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        HighlightTile(photos[0], Modifier.weight(1f).fillMaxHeight())
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        ) {
                            HighlightTile(photos[1], Modifier.weight(1f).fillMaxWidth())
                            HighlightTile(photos[2], Modifier.weight(1f).fillMaxWidth())
                        }
                    }

                    else -> Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        ) {
                            HighlightTile(photos[0], Modifier.weight(1f).fillMaxHeight())
                            HighlightTile(photos[1], Modifier.weight(1f).fillMaxHeight())
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        ) {
                            HighlightTile(photos[2], Modifier.weight(1f).fillMaxHeight())
                            HighlightTile(photos[3], Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                }

                ReviewHighlightLayout.STRIPS -> Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    for (photo in photos.take(7)) {
                        HighlightTile(photo, Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

@Composable
private fun HighlightTile(media: MediaDTO, modifier: Modifier = Modifier) {
    val maxDecodePx = with(LocalDensity.current) { 260.dp.roundToPx() }
    AuthenticatedMediaImage(
        path = media.url,
        fallbackPath = media.thumbUrl,
        mimeTypeHint = media.mimeType,
        contentScale = ContentScale.Crop,
        showsPlaceholderChrome = false,
        maxDecodePx = maxDecodePx,
        modifier = modifier,
    )
}
