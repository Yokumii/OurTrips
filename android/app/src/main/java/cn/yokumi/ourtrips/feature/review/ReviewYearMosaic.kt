package cn.yokumi.ourtrips.feature.review

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.YearPaletteDefaultColor
import cn.yokumi.ourtrips.core.text.DateText

private const val MAX_DAYS_PER_MONTH = 31

/**
 * 单年 365 天日历墙（对齐 iOS `yearMosaicSection`）：
 * 12 行（1–12 月）× 31 列固定槽位；展示照片高亮块、纯文字墨块、连续旅程色带与底部图例，
 * 点击任意有记录的日子跳转至日历 Tab 对应当天。
 */
@Composable
internal fun ReviewYearMosaicSection(
    mosaic: ReviewYearMosaicData,
    onOpenCalendarDate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = YearPaletteDefaultColor
    val wordsColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
    val tripBandColor = accent.copy(alpha = 0.16f)
    val tripDotColor = accent.copy(alpha = 0.38f)
    val emptyDotColor = MaterialTheme.colorScheme.outline

    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = modifier.fillMaxWidth()) {
        EditorialSectionHeader(
            title = stringResource(R.string.review_section_every_day),
            detail = stringResource(R.string.review_mosaic_detail, mosaic.totalActiveDays),
        )

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("review.yearMosaic"),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(13.dp),
            ) {
                for ((month, totalMoments, days) in mosaic.months) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = DateText.formatMonthCompact(month),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = FontFamily.Monospace,
                            ),
                            color = MaterialTheme.colorScheme.tertiary,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            modifier = Modifier.width(28.dp),
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            for (day in days) {
                                MosaicDayCell(
                                    day = day,
                                    accent = accent,
                                    wordsColor = wordsColor,
                                    tripBandColor = tripBandColor,
                                    tripDotColor = tripDotColor,
                                    emptyDotColor = emptyDotColor,
                                    onClick = if (day.hasRecords) {
                                        { onOpenCalendarDate(day.dateKey) }
                                    } else {
                                        null
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(MAX_DAYS_PER_MONTH - days.size) {
                                Spacer(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(13.dp),
                                )
                            }
                        }

                        Text(
                            text = if (totalMoments > 0) totalMoments.toString() else "",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.tertiary,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            modifier = Modifier.width(20.dp),
                        )
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                ) {
                    MosaicLegendItem(
                        color = accent,
                        label = stringResource(R.string.review_mosaic_legend_photo),
                        isBand = false,
                    )
                    MosaicLegendItem(
                        color = wordsColor,
                        label = stringResource(R.string.review_mosaic_legend_words),
                        isBand = false,
                    )
                    MosaicLegendItem(
                        color = accent.copy(alpha = 0.22f),
                        label = stringResource(R.string.review_mosaic_legend_trip),
                        isBand = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun MosaicDayCell(
    day: ReviewMosaicDay,
    accent: Color,
    wordsColor: Color,
    tripBandColor: Color,
    tripDotColor: Color,
    emptyDotColor: Color,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val cellModifier = modifier
        .height(13.dp)
        .let { base ->
            if (onClick != null) {
                base
                    .testTag("review.mosaic.${day.dateKey}")
                    .clickable(onClick = onClick)
            } else {
                base
            }
        }

    Box(
        contentAlignment = Alignment.Center,
        modifier = cellModifier,
    ) {
        if (day.inTrip) {
            val bandShape = RoundedCornerShape(
                topStart = if (day.prevInTrip) 0.dp else 4.dp,
                bottomStart = if (day.prevInTrip) 0.dp else 4.dp,
                topEnd = if (day.nextInTrip) 0.dp else 4.dp,
                bottomEnd = if (day.nextInTrip) 0.dp else 4.dp,
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(tripBandColor, bandShape),
            )
        }

        when {
            day.hasPhoto -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 1.dp, vertical = 2.dp)
                    .background(accent, RoundedCornerShape(2.5.dp)),
            )

            day.hasWords -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 1.dp, vertical = 2.dp)
                    .background(wordsColor, RoundedCornerShape(2.5.dp)),
            )

            else -> Box(
                modifier = Modifier
                    .size(3.dp)
                    .background(if (day.inTrip) tripDotColor else emptyDotColor, CircleShape),
            )
        }
    }
}

@Composable
private fun MosaicLegendItem(color: Color, label: String, isBand: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (isBand) {
            Box(
                modifier = Modifier
                    .size(width = 14.dp, height = 7.dp)
                    .background(color, CircleShape),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(color, RoundedCornerShape(2.dp)),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.tertiary,
            maxLines = 1,
        )
    }
}
