package cn.yokumi.ourtrips.feature.review

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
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
import kotlin.math.abs

private const val MAX_DAYS_PER_MONTH = 31
private val MOSAIC_ROW_TOUCH_HEIGHT = 17.dp
private val MOSAIC_STRIP_VISUAL_HEIGHT = 13.dp
private val MOSAIC_TAP_SNAP_RADIUS = 18.dp

/**
 * 单年 365 天日历墙（对齐 iOS `yearMosaicSection`）：
 * 12 行（1–12 月）× 31 列固定槽位；按月用单张 [Canvas] 绘制照片高亮块、纯文字墨块与连续旅程色带，
 * 点击任意有记录的日子（含近邻触控吸附）跳转至日历 Tab 对应当天。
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
    val locale = LocalLocale.current.platformLocale
    val snapRadiusPx = with(LocalDensity.current) { MOSAIC_TAP_SNAP_RADIUS.toPx() }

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
                verticalArrangement = Arrangement.spacedBy(2.dp),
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
                            text = DateText.formatMonthCompact(month, locale = locale),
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

                        MosaicMonthStripCanvas(
                            month = month,
                            days = days,
                            hasActiveDays = totalMoments > 0,
                            accent = accent,
                            wordsColor = wordsColor,
                            tripBandColor = tripBandColor,
                            tripDotColor = tripDotColor,
                            emptyDotColor = emptyDotColor,
                            snapRadiusPx = snapRadiusPx,
                            onOpenCalendarDate = onOpenCalendarDate,
                            modifier = Modifier
                                .weight(1f)
                                .height(MOSAIC_ROW_TOUCH_HEIGHT),
                        )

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
                    modifier = Modifier.padding(top = 6.dp),
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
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
private fun MosaicMonthStripCanvas(
    month: Int,
    days: List<ReviewMosaicDay>,
    hasActiveDays: Boolean,
    accent: Color,
    wordsColor: Color,
    tripBandColor: Color,
    tripDotColor: Color,
    emptyDotColor: Color,
    snapRadiusPx: Float,
    onOpenCalendarDate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestDays by rememberUpdatedState(days)
    val latestSnapRadiusPx by rememberUpdatedState(snapRadiusPx)
    val latestOnOpenCalendarDate by rememberUpdatedState(onOpenCalendarDate)

    val interactiveModifier = if (hasActiveDays) {
        modifier
            .testTag("review.mosaic.month.$month")
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val dateKey = resolveMosaicTapDateKey(
                        days = latestDays,
                        xPx = offset.x,
                        widthPx = size.width.toFloat(),
                        snapRadiusPx = latestSnapRadiusPx,
                    )
                    if (dateKey != null) {
                        latestOnOpenCalendarDate(dateKey)
                    }
                }
            }
    } else {
        modifier
    }

    Canvas(modifier = interactiveModifier) {
        if (size.width <= 0f || size.height <= 0f || days.isEmpty()) return@Canvas

        val cellWidth = size.width / MAX_DAYS_PER_MONTH
        val stripHeight = MOSAIC_STRIP_VISUAL_HEIGHT.toPx().coerceAtMost(size.height)
        val stripTop = (size.height - stripHeight) / 2f
        val bandCorner = CornerRadius(4.dp.toPx())
        val blockCorner = CornerRadius(2.5.dp.toPx())
        val padX = 1.dp.toPx()
        val padY = 2.dp.toPx()
        val dotRadius = 1.5.dp.toPx()
        val centerY = stripTop + stripHeight / 2f

        // 1. 连续旅程色带：按连续区间合并绘制圆角胶囊，避免逐格拼接缝隙。
        var idx = 0
        while (idx < days.size) {
            if (!days[idx].inTrip) {
                idx += 1
                continue
            }
            val startIdx = idx
            while (idx + 1 < days.size && days[idx + 1].inTrip) {
                idx += 1
            }
            val left = startIdx * cellWidth
            val width = (idx - startIdx + 1) * cellWidth
            drawRoundRect(
                color = tripBandColor,
                topLeft = Offset(left, stripTop),
                size = Size(width, stripHeight),
                cornerRadius = bandCorner,
            )
            idx += 1
        }

        // 2. 每日标记（照片高亮块 / 文字墨块 / 空日圆点）。
        val blockWidth = (cellWidth - padX * 2f).coerceAtLeast(1f)
        val blockHeight = (stripHeight - padY * 2f).coerceAtLeast(1f)
        for (i in days.indices) {
            val day = days[i]
            val cellLeft = i * cellWidth
            when {
                day.hasPhoto -> drawRoundRect(
                    color = accent,
                    topLeft = Offset(cellLeft + padX, stripTop + padY),
                    size = Size(blockWidth, blockHeight),
                    cornerRadius = blockCorner,
                )

                day.hasWords -> drawRoundRect(
                    color = wordsColor,
                    topLeft = Offset(cellLeft + padX, stripTop + padY),
                    size = Size(blockWidth, blockHeight),
                    cornerRadius = blockCorner,
                )

                else -> drawCircle(
                    color = if (day.inTrip) tripDotColor else emptyDotColor,
                    radius = dotRadius,
                    center = Offset(cellLeft + cellWidth / 2f, centerY),
                )
            }
        }
    }
}

/**
 * 将单月日历条上的横向点击坐标解析为有记录的日期键：
 * 优先精确命中当前槽位；若当前槽位无记录，则在 [snapRadiusPx] 触控半径内吸附最近的有记录日期。
 */
internal fun resolveMosaicTapDateKey(
    days: List<ReviewMosaicDay>,
    xPx: Float,
    widthPx: Float,
    snapRadiusPx: Float,
): String? {
    if (days.isEmpty() || widthPx <= 0f) return null
    val cellWidth = widthPx / MAX_DAYS_PER_MONTH
    val directIndex = (xPx / cellWidth).toInt().coerceIn(0, MAX_DAYS_PER_MONTH - 1)
    if (directIndex < days.size && days[directIndex].hasRecords) {
        return days[directIndex].dateKey
    }

    var bestDateKey: String? = null
    var bestDistance = snapRadiusPx
    for (i in days.indices) {
        val day = days[i]
        if (!day.hasRecords) continue
        val centerX = (i + 0.5f) * cellWidth
        val dist = abs(centerX - xPx)
        if (dist <= bestDistance) {
            bestDistance = dist
            bestDateKey = day.dateKey
        }
    }
    return bestDateKey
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
