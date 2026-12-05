package cn.yokumi.ourtrips.feature.review

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaImage
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.text.CurrencyText
import java.text.NumberFormat
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val HeroSaturationFilter: ColorFilter =
    ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.1f) })

private data class MeasuredCutoutTitle(val style: TextStyle, val maskLayout: TextLayoutResult)

/**
 * 回顾顶部区域：副标题 + 巨型照片拼贴镂空标题（[HeroCutoutTitle]）+ 多币种统计网格。
 */
@Composable
internal fun ReviewHeroSection(state: ReviewUiState, modifier: Modifier = Modifier) {
    val roleSuffix = if (state.isOrganization) {
        stringResource(R.string.review_subtitle_org, state.memberCount)
    } else {
        stringResource(R.string.review_subtitle_personal)
    }
    val subtitle = stringResource(R.string.review_subtitle_format, state.spaceName, roleSuffix)
    val heroText = if (state.isLife) {
        stringResource(R.string.review_year_life)
    } else {
        state.selectedYear.toString()
    }
    val colCount = if (state.heroStats.size <= 4) 2 else 3
    val locale = LocalLocale.current.platformLocale
    val numberFormat = remember(locale) { NumberFormat.getIntegerInstance(locale) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            HeroCutoutTitle(
                text = heroText,
                isLife = state.isLife,
                media = state.collageMedia,
                fallbackInk = MaterialTheme.colorScheme.onBackground,
            )
        }

        val rows = state.heroStats.chunked(colCount)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            for (rowStats in rows) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    for (stat in rowStats) {
                        HeroStatCard(
                            stat = stat,
                            numberFormat = numberFormat,
                            compact = colCount == 3,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(colCount - rowStats.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * 巨型照片拼贴镂空标题（对齐 iOS `HeroCutoutTitleView`）：
 * 网格行列按照片数自适应（`<=1` 1×1、`2` 1×2、`>=3` 2×cols，人生最多 4 列、单年最多 5 列），
 * 在离屏层用 `BlendMode.DstIn` 以巨型黑体字形裁切拼贴网格；无照片时直出墨色文字。
 */
@Composable
internal fun HeroCutoutTitle(
    text: String,
    isLife: Boolean,
    media: List<MediaDTO>,
    fallbackInk: Color,
    modifier: Modifier = Modifier,
) {
    val baseFontSizeSp = if (isLife) 88f else 92f
    val letterSpacingSp = if (isLife) -2f else -4f
    val fontFeatureSettings = if (isLife) null else "tnum"
    val baseStyle = MaterialTheme.typography.displayLarge
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val maxWidthPx = with(density) { maxWidth.toPx().roundToInt().coerceAtLeast(1) }
        val measuredTitle = remember(
            text,
            baseFontSizeSp,
            letterSpacingSp,
            fontFeatureSettings,
            maxWidthPx,
            density.fontScale,
            baseStyle,
            textMeasurer,
        ) {
            val minSize = baseFontSizeSp * 0.52f
            var candidate = baseFontSizeSp
            var bestStyle = baseStyle.copy(
                fontSize = candidate.sp,
                lineHeight = (candidate * 1.05f).sp,
                fontWeight = FontWeight.Black,
                letterSpacing = letterSpacingSp.sp,
                fontFeatureSettings = fontFeatureSettings,
            )
            var bestLayout = textMeasurer.measure(
                text = text,
                style = bestStyle.copy(color = Color.Black),
                maxLines = 1,
                softWrap = false,
            )
            while (bestLayout.size.width > maxWidthPx && candidate > minSize) {
                candidate = (candidate - 4f).coerceAtLeast(minSize)
                bestStyle = baseStyle.copy(
                    fontSize = candidate.sp,
                    lineHeight = (candidate * 1.05f).sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = letterSpacingSp.sp,
                    fontFeatureSettings = fontFeatureSettings,
                )
                bestLayout = textMeasurer.measure(
                    text = text,
                    style = bestStyle.copy(color = Color.Black),
                    maxLines = 1,
                    softWrap = false,
                )
            }
            val clippedMaskLayout = if (bestLayout.size.width > maxWidthPx) {
                textMeasurer.measure(
                    text = text,
                    style = bestStyle.copy(color = Color.Black),
                    maxLines = 1,
                    softWrap = false,
                    constraints = Constraints(maxWidth = maxWidthPx),
                )
            } else {
                bestLayout
            }
            MeasuredCutoutTitle(style = bestStyle, maskLayout = clippedMaskLayout)
        }

        if (media.isEmpty()) {
            Text(
                text = text,
                style = measuredTitle.style,
                color = fallbackInk,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("review.heroTitle"),
            )
        } else {
            val (gridRows, gridCols) = cutoutGridDimensions(media.size, isLife = isLife)
            Box(
                modifier = Modifier
                    .wrapContentSize(Alignment.CenterStart)
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
            ) {
                // 不可见文本锚定精确文字边界，同时保留无障碍与 UI 测试语义。
                Text(
                    text = text,
                    style = measuredTitle.style,
                    color = fallbackInk,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .alpha(0f)
                        .testTag("review.heroTitle"),
                )

                // 紧贴文字外接矩形的照片拼贴网格。
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(fallbackInk),
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        for (row in 0 until gridRows) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                            ) {
                                for (col in 0 until gridCols) {
                                    val item = media[(row * gridCols + col) % media.size]
                                    AuthenticatedMediaImage(
                                        path = item.thumbUrl,
                                        mimeTypeHint = item.mimeType,
                                        contentScale = ContentScale.Crop,
                                        placeholderColor = fallbackInk,
                                        colorFilter = HeroSaturationFilter,
                                        showsPlaceholderChrome = false,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight(),
                                    )
                                }
                            }
                        }
                    }
                }

                // 复用已缓存的字形排版结果，使用 DstIn 混合模式仅保留笔画范围内的照片像素。
                Canvas(modifier = Modifier.matchParentSize()) {
                    drawText(
                        textLayoutResult = measuredTitle.maskLayout,
                        blendMode = BlendMode.DstIn,
                    )
                }
            }
        }
    }
}

internal fun cutoutGridDimensions(mediaCount: Int, isLife: Boolean): Pair<Int, Int> {
    if (mediaCount <= 1) return 1 to 1
    if (mediaCount == 2) return 1 to 2
    val maxCols = if (isLife) 4 else 5
    val cols = min(maxCols, max(2, (mediaCount + 1) / 2))
    return 2 to cols
}

@Composable
private fun HeroStatCard(
    stat: ReviewHeroStat,
    numberFormat: NumberFormat,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val (valueText, labelText) = when (stat) {
        is ReviewHeroStat.Moments -> numberFormat.format(stat.count) to stringResource(R.string.review_stat_moments)

        is ReviewHeroStat.Photos -> numberFormat.format(stat.count) to stringResource(R.string.review_stat_photos)

        is ReviewHeroStat.ActiveDays -> numberFormat.format(stat.count) to stringResource(R.string.review_stat_days)

        is ReviewHeroStat.Cities -> numberFormat.format(stat.count) to stringResource(R.string.review_stat_cities)

        is ReviewHeroStat.DrivingKm -> numberFormat.format(stat.km) to stringResource(R.string.review_stat_driving_km)

        is ReviewHeroStat.TripKm -> numberFormat.format(stat.km) to stringResource(R.string.review_stat_trip_km)

        is ReviewHeroStat.CnySpending -> {
            numberFormat.format(stat.amountRounded) to stringResource(R.string.review_stat_cny_spending)
        }

        is ReviewHeroStat.ForeignSpending -> {
            CurrencyText.formatCurrency(stat.total, stat.currency) to
                stringResource(R.string.review_stat_foreign_spending, stat.currency)
        }
    }

    Surface(
        shape = RoundedCornerShape(15.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(13.dp),
        ) {
            Text(
                text = valueText,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = if (compact) 21.sp else 25.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.6).sp,
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 「人生」模式下的「每一年」分组表格，点击行直接切换进入对应年份视图。 */
@Composable
internal fun ReviewLifeYearsSection(
    rows: List<ReviewLifeYearRow>,
    onSelectYear: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (rows.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = modifier.fillMaxWidth()) {
        EditorialSectionHeader(
            title = stringResource(R.string.review_section_every_year),
            leads = listOf(rows.size.toString() to stringResource(R.string.review_unit_years)),
        )

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                rows.forEachIndexed { index, row ->
                    val baseSummary = stringResource(
                        R.string.review_life_year_summary,
                        row.moments,
                        row.days,
                        row.cities,
                    )
                    val tripsSuffix = if (row.trips > 0) {
                        stringResource(R.string.review_life_year_trips_suffix, row.trips)
                    } else {
                        ""
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("review.lifeYear.${row.year}")
                            .clickable(role = Role.Button) { onSelectYear(row.year) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Text(
                            text = row.year.toString(),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.5).sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = baseSummary + tripsSuffix,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (index < rows.lastIndex) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(start = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

/** 回顾各分区共用的暖纸编辑风标题头：区段标题 + 可选右侧摘要 + 大号等宽领先数字。 */
@Composable
internal fun EditorialSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    leads: List<Pair<String, String>> = emptyList(),
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = detail != null),
            )
            if (detail != null) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.tertiary,
                    maxLines = 1,
                )
            }
        }

        if (leads.isNotEmpty()) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                for ((value, unit) in leads) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = value,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-1).sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            modifier = Modifier.alignByBaseline(),
                        )
                        Text(
                            text = unit,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.alignByBaseline(),
                        )
                    }
                }
            }
        }
    }
}
