package cn.yokumi.ourtrips.feature.playback

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaImage
import cn.yokumi.ourtrips.core.model.CostInfo
import cn.yokumi.ourtrips.core.model.CostKind
import cn.yokumi.ourtrips.core.model.CostVerdict
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.text.CurrencyText
import cn.yokumi.ourtrips.core.text.DateText
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt

/** 获取当前 Compose 配置对应的平台 Locale（兼容 API 24+）。 */
@Composable
internal fun currentPlatformLocale(): Locale = LocalLocale.current.platformLocale

/** 格式化时钟中的日期与时间段（`5 月 2 日 14:30` / `May 2 14:30`）。 */
internal fun formatClockDateTime(clock: PlaybackClock, locale: Locale): String {
    val dateStr = DateText.formatDate(clock.dateKey, includeYear = false, locale = locale)
    val time = clock.time
    return if (!time.isNullOrEmpty()) "$dateStr $time" else dateStr
}

/** 格式化指定幻灯片在迷你条与进度条预览胶囊中的展示标签。 */
@Composable
internal fun playbackSlideLabel(slide: PlaybackSlide, stops: List<PlaybackStop>, locale: Locale): String =
    when (slide) {
        PlaybackSlide.Intro -> stringResource(R.string.playback_slide_intro)

        is PlaybackSlide.Day -> {
            val dayLabel = stringResource(R.string.playback_day_label, slide.day)
            val dateStr = DateText.formatDate(slide.dateKey, includeYear = false, locale = locale)
            "$dayLabel · $dateStr"
        }

        is PlaybackSlide.Stop -> {
            val stop = stops.getOrNull(slide.stopIndex)
            if (stop == null) {
                ""
            } else {
                val dayLabel = stringResource(R.string.playback_day_label, stop.day)
                val placeText = stop.shortPlaceName ?: stringResource(R.string.playback_en_route)
                "$dayLabel · $placeText"
            }
        }

        PlaybackSlide.Summary -> stringResource(R.string.playback_slide_summary)
    }

/** 旅程回顾指标项多语言标签。 */
@Composable
internal fun playbackStatLabel(kind: PlaybackStatKind): String = when (kind) {
    PlaybackStatKind.DAYS -> stringResource(R.string.playback_stat_days)
    PlaybackStatKind.MOMENTS -> stringResource(R.string.playback_stat_moments)
    PlaybackStatKind.PLACES -> stringResource(R.string.playback_stat_places)
    PlaybackStatKind.PHOTOS -> stringResource(R.string.playback_stat_photos)
    PlaybackStatKind.DRIVING_KM -> stringResource(R.string.playback_stat_driving_km)
    PlaybackStatKind.DRIVING_HOURS -> stringResource(R.string.playback_stat_driving_hours)
    PlaybackStatKind.TOTAL_KM -> stringResource(R.string.playback_stat_total_km)
}

/** 过滤出进度条应展示的页面索引：排除无播放时长的总结页，并按需排除每日开篇页。 */
internal fun progressBarSlides(
    slides: List<PlaybackSlide>,
    includeDayOpeners: Boolean,
): List<Pair<Int, PlaybackSlide>> = slides.mapIndexedNotNull { index, slide ->
    when {
        slide == PlaybackSlide.Summary -> null
        !includeDayOpeners && slide.isDayOpener -> null
        else -> index to slide
    }
}

/** 计算分段进度条中单个分段的填充比例（0f..1f）。 */
internal fun segmentProgressAmount(segmentIndex: Int, currentSlideIndex: Int, currentSlideProgress: Float): Float =
    when {
        segmentIndex < currentSlideIndex -> 1f
        segmentIndex > currentSlideIndex -> 0f
        else -> currentSlideProgress.coerceIn(0f, 1f)
    }

/**
 * 可点击与拖拽定位的分段故事进度条（对齐 iOS `segmentedProgressBar`）：
 * 拖拽时触发触觉反馈，并在手指上方展示目标页的悬浮预览胶囊；
 * 当前段的高频进度读取限定在 `drawBehind` 阶段，避免 30fps 更新触发 `Row` 与外层卡片重组。
 */
@Composable
internal fun PlaybackSegmentedProgressBar(
    state: TripPlaybackUiState,
    currentSlideProgressProvider: () -> Float,
    tripAccent: Color,
    includeDayOpeners: Boolean,
    barHeight: Dp,
    showsTooltip: Boolean,
    onJumpToSlide: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val indexedSlides = remember(state.slides, includeDayOpeners) {
        progressBarSlides(slides = state.slides, includeDayOpeners = includeDayOpeners)
    }
    if (indexedSlides.isEmpty()) return

    val locale = currentPlatformLocale()
    val haptic = LocalHapticFeedback.current
    val latestOnJump by rememberUpdatedState(onJumpToSlide)
    val latestIndexed by rememberUpdatedState(indexedSlides)

    var barWidthPx by remember { mutableIntStateOf(1) }
    var scrubbingSlideIndex by remember { mutableStateOf<Int?>(null) }
    var scrubbingX by remember { mutableFloatStateOf(0f) }

    fun resolveActualSlideIndex(xPx: Float): Int {
        val list = latestIndexed
        val width = barWidthPx.coerceAtLeast(1).toFloat()
        val frac = (xPx / width).coerceIn(0f, 0.9999f)
        val visualIdx = floor(frac * list.size).toInt().coerceIn(0, list.lastIndex)
        return list[visualIdx].first
    }

    val spacing = if (indexedSlides.size > 24) 2.dp else 3.dp

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .fillMaxWidth()
            .height(18.dp)
            .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(indexedSlides.size) {
                detectTapGestures { offset ->
                    val target = resolveActualSlideIndex(offset.x)
                    latestOnJump(target)
                }
            }
            .pointerInput(indexedSlides.size) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val target = resolveActualSlideIndex(offset.x)
                        scrubbingSlideIndex = target
                        scrubbingX = offset.x
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val x = change.position.x
                        val target = resolveActualSlideIndex(x)
                        if (scrubbingSlideIndex != target) {
                            scrubbingSlideIndex = target
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        scrubbingX = x
                    },
                    onDragEnd = {
                        val target = scrubbingSlideIndex
                        scrubbingSlideIndex = null
                        if (target != null) latestOnJump(target)
                    },
                    onDragCancel = {
                        scrubbingSlideIndex = null
                    },
                )
            },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            val currentSlideIndex = state.slideIndex
            for ((actualIdx, _) in indexedSlides) {
                val isScrubTarget = scrubbingSlideIndex == actualIdx
                val segHeight = if (isScrubTarget) barHeight + 1.5.dp else barHeight
                val trackColor = MaterialTheme.colorScheme.outline.copy(alpha = if (isScrubTarget) 1f else 0.85f)
                val fillColor = if (isScrubTarget) tripAccent else MaterialTheme.colorScheme.onSurface

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(segHeight)
                        .clip(CircleShape)
                        .background(trackColor)
                        .drawBehind {
                            val fill = segmentProgressAmount(
                                segmentIndex = actualIdx,
                                currentSlideIndex = currentSlideIndex,
                                currentSlideProgress = if (actualIdx == currentSlideIndex) {
                                    currentSlideProgressProvider()
                                } else {
                                    0f
                                },
                            )
                            if (fill > 0f) {
                                drawRoundRect(
                                    color = fillColor,
                                    size = Size(width = size.width * fill, height = size.height),
                                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                                )
                            }
                        },
                )
            }
        }

        val scrubIdx = scrubbingSlideIndex
        if (showsTooltip && scrubIdx != null && scrubIdx in state.slides.indices) {
            val tipText = playbackSlideLabel(state.slides[scrubIdx], state.stops, locale)
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shadowElevation = 6.dp,
                tonalElevation = 0.dp,
                modifier = Modifier
                    .offset(y = (-26).dp)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val maxX = (barWidthPx - placeable.width).coerceAtLeast(0)
                        val desiredX = (scrubbingX - placeable.width / 2f).roundToInt().coerceIn(0, maxX)
                        layout(placeable.width, placeable.height) {
                            placeable.placeRelative(x = desiredX, y = 0)
                        }
                    },
            ) {
                Text(
                    text = tipText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/** 3 张代表性封面照片横向拼图条（用于开头与回顾页）。 */
@Composable
internal fun PlaybackCoverMosaic(media: List<MediaDTO>, modifier: Modifier = Modifier) {
    if (media.isEmpty()) return
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        for (item in media) {
            AuthenticatedMediaImage(
                path = item.thumbUrl,
                mimeTypeHint = item.mimeType,
                contentScale = ContentScale.Crop,
                showsPlaceholderChrome = false,
                maxDecodePx = 384,
                modifier = Modifier
                    .weight(1f)
                    .height(82.dp)
                    .clip(RoundedCornerShape(9.dp)),
            )
        }
    }
}

/** 回放站点卡片内的单行紧凑消费 / 美食评价条（对齐 iOS `stopCostBadge`）。 */
@Composable
internal fun PlaybackStopCostRow(cost: CostInfo, modifier: Modifier = Modifier) {
    val colors = OurTripsThemeDefaults.colors
    val locale = currentPlatformLocale()
    val isFood = cost.kind == CostKind.FOOD
    val separator = if (locale.language == "zh") "、" else ", "
    val itemText = cost.items.joinToString(separator)
    val title = itemText.ifEmpty {
        stringResource(if (isFood) R.string.playback_cost_food_default else R.string.playback_cost_general_default)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(colors.inlineFill)
            .padding(horizontal = 9.dp, vertical = 6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f),
        ) {
            Icon(
                imageVector = if (isFood) Icons.Outlined.Restaurant else Icons.AutoMirrored.Outlined.ReceiptLong,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            cost.verdict?.let { verdict ->
                val verdictColor = when (verdict) {
                    CostVerdict.GOOD -> colors.good
                    CostVerdict.OK -> colors.warn
                    CostVerdict.BAD -> colors.danger
                }
                val labelRes = when (cost.kind) {
                    CostKind.FOOD -> when (verdict) {
                        CostVerdict.GOOD -> R.string.verdict_food_good
                        CostVerdict.OK -> R.string.verdict_food_ok
                        CostVerdict.BAD -> R.string.verdict_food_bad
                    }

                    CostKind.GENERAL -> when (verdict) {
                        CostVerdict.GOOD -> R.string.verdict_general_good
                        CostVerdict.OK -> R.string.verdict_general_ok
                        CostVerdict.BAD -> R.string.verdict_general_bad
                    }
                }
                Text(
                    text = stringResource(labelRes),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = verdictColor,
                    maxLines = 1,
                    modifier = Modifier
                        .background(verdictColor.copy(alpha = 0.12f), CircleShape)
                        .padding(horizontal = 6.dp, vertical = 1.5.dp),
                )
            }
        }
        cost.amount?.takeIf { it > 0.0 }?.let { amount ->
            Text(
                text = CurrencyText.formatCurrency(amount, cost.currency),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum",
                ),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** 回顾总结页共用的统计网格（标准卡片紧凑态与沉浸放映宽敞态共用）。 */
@Composable
internal fun PlaybackSummaryStatsGrid(
    stats: List<PlaybackSummaryStat>,
    columns: Int,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    if (stats.isEmpty() || columns <= 0) return
    val colors = OurTripsThemeDefaults.colors
    val rows = remember(stats, columns) { stats.chunked(columns) }
    val gridSpacing = if (compact) 6.dp else 8.dp
    val cellSpacing = if (compact) 1.dp else 2.dp
    val cornerRadius = if (compact) 10.dp else 12.dp
    val horizontalPadding = if (compact) 10.dp else 12.dp
    val verticalPadding = if (compact) 7.dp else 9.dp
    val valueStyle = (if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium).copy(
        fontFamily = FontFamily.Monospace,
        fontFeatureSettings = "tnum",
    )
    val labelStyle = if (compact) {
        MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp)
    } else {
        MaterialTheme.typography.labelSmall
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(gridSpacing),
        modifier = modifier,
    ) {
        for (row in rows) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(gridSpacing),
                modifier = Modifier.fillMaxWidth(),
            ) {
                for (stat in row) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(cellSpacing),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(cornerRadius))
                            .background(colors.inlineFill)
                            .padding(horizontal = horizontalPadding, vertical = verticalPadding),
                    ) {
                        Text(
                            text = stat.value,
                            style = valueStyle,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                        Text(
                            text = playbackStatLabel(stat.kind),
                            style = labelStyle,
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(columns - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** 回放顶部与沉浸控制坞共用的毛玻璃圆形操作按钮（外层保障 44dp 触控热区，视觉保持 38dp）。 */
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
            color = colors.glass,
            border = BorderStroke(1.dp, colors.glassBorder),
            shadowElevation = 8.dp,
            tonalElevation = 0.dp,
            modifier = Modifier
                .size(38.dp)
                .alpha(if (enabled) 1f else 0.4f),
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
}
