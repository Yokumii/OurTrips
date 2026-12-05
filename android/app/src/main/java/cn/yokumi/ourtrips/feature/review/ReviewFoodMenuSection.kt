package cn.yokumi.ourtrips.feature.review

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaImage
import cn.yokumi.ourtrips.core.text.CurrencyText
import cn.yokumi.ourtrips.core.text.DateText
import java.util.Locale
import kotlin.math.max

private val MenuGrayscaleFilter: ColorFilter =
    ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
private val DishRowGap = 10.dp
private val DishLeaderMinWidth = 14.dp

/**
 * 双边框衬线体餐厅菜单（对齐 iOS `foodMenuSection`）：
 * 外层 18dp 圆角边框 + 内缩 5dp 第二道细边框；按招牌（绿）/ 家常（琥珀）/ 避雷（红）三组陈列，
 * 带圆盘缩略图（避雷去色 + 删除线）与点状引导线。
 */
@Composable
internal fun ReviewFoodMenuSection(
    menu: ReviewFoodMenuData,
    isLife: Boolean,
    onOpenCalendarDate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (menu.courses.isEmpty()) return

    val isChinese = LocalLocale.current.language == "zh"
    val outerShape = RoundedCornerShape(18.dp)
    val innerShape = RoundedCornerShape(13.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("review.foodMenu")
            .background(MaterialTheme.colorScheme.surfaceVariant, outerShape)
            .border(1.dp, MaterialTheme.colorScheme.outline, outerShape)
            .padding(5.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline, innerShape)
            .padding(horizontal = 11.dp, vertical = 15.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.fillMaxWidth()) {
            // 餐厅菜单报头
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(28.dp)
                            .height(0.75.dp)
                            .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)),
                    )
                    Text(
                        text = menu.yearSpanLabel ?: stringResource(R.string.app_name),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 2.5.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 1,
                    )
                    Box(
                        modifier = Modifier
                            .width(28.dp)
                            .height(0.75.dp)
                            .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)),
                    )
                }

                Text(
                    text = stringResource(
                        if (isLife) R.string.review_menu_title_life else R.string.review_menu_title_year,
                    ),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Serif,
                        letterSpacing = if (isChinese) 6.sp else 1.5.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = if (isChinese) 6.dp else 0.dp),
                )

                val summaryText = if (menu.citiesCount > 1) {
                    stringResource(R.string.review_menu_dishes_cities, menu.total, menu.citiesCount)
                } else {
                    stringResource(R.string.review_menu_dishes, menu.total)
                }
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            // 菜品分组
            val semanticColors = OurTripsThemeDefaults.colors
            for (course in menu.courses) {
                val (courseTitle, courseColor) = when (course.kind) {
                    ReviewFoodCourseKind.SIGNATURE -> {
                        stringResource(R.string.review_menu_course_signature) to semanticColors.good
                    }

                    ReviewFoodCourseKind.DAILY -> {
                        stringResource(R.string.review_menu_course_daily) to semanticColors.warn
                    }

                    ReviewFoodCourseKind.AVOID -> {
                        stringResource(R.string.review_menu_course_avoid) to semanticColors.danger
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(courseColor, CircleShape),
                        )
                        Text(
                            text = courseTitle,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Serif,
                                letterSpacing = if (isChinese) 3.sp else 0.5.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(1.dp)
                                .background(MaterialTheme.colorScheme.outline),
                        )
                        Text(
                            text = stringResource(R.string.review_menu_dishes, course.items.size),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        for (dish in course.items) {
                            FoodMenuDishRow(
                                dish = dish,
                                isAvoid = course.isAvoid,
                                isLife = isLife,
                                onClick = { onOpenCalendarDate(dish.moment.dateKey) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 按当前语言拼接菜品名称（中文使用顿号「、」，英文及其他语言使用「, 」），无菜品时回退地点名。 */
internal fun ReviewFoodDish.formattedTitle(locale: Locale): String? = when {
    dishItems.isNotEmpty() -> dishItems.joinToString(if (locale.language == "zh") "、" else ", ")
    !fallbackPlaceName.isNullOrEmpty() -> fallbackPlaceName
    else -> null
}

@Composable
private fun FoodMenuDishRow(dish: ReviewFoodDish, isAvoid: Boolean, isLife: Boolean, onClick: () -> Unit) {
    val locale = LocalLocale.current.platformLocale
    val title = dish.formattedTitle(locale) ?: stringResource(R.string.review_food_default_title)
    val leaderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
    val hasCity = dish.displayCity.isNotEmpty()

    val rowModifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(10.dp))
        .testTag("review.foodItem.${dish.moment.id}")
        .clickable(role = Role.Button, onClick = onClick)
        .padding(vertical = 2.dp)

    if (!hasCity) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DishRowGap),
            modifier = rowModifier,
        ) {
            DishThumb(dish = dish, isAvoid = isAvoid)
            DishTitleColumn(
                title = title,
                dish = dish,
                isAvoid = isAvoid,
                isLife = isLife,
                locale = locale,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(4.dp))
        }
        return
    }

    // 自定义四槽位布局（头像 / 菜名与副标题 / 点状引导线 / 右对齐城市）：
    // 先测量固定宽度的头像与城市标签，再将剩余空间（扣留引导线最小宽度）尽量让给菜名，
    // 最后把实际剩余宽度全部交给引导线，避免双向 weight(1f) 导致的 50/50 截断与右侧留白。
    Layout(
        content = {
            DishThumb(dish = dish, isAvoid = isAvoid)
            DishTitleColumn(
                title = title,
                dish = dish,
                isAvoid = isAvoid,
                isLife = isLife,
                locale = locale,
            )
            DottedLeaderLine(
                color = leaderColor,
                modifier = Modifier.height(1.dp),
            )
            Text(
                text = dish.displayCity,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        },
        modifier = rowModifier,
    ) { measurables, constraints ->
        val gapPx = DishRowGap.roundToPx()
        val minLeaderPx = DishLeaderMinWidth.roundToPx()
        val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)

        val thumbPlaceable = measurables[0].measure(looseConstraints)
        val cityPlaceable = measurables[3].measure(looseConstraints)

        val totalWidth = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            constraints.minWidth
        }
        val fixedWidth = thumbPlaceable.width + cityPlaceable.width + gapPx * 3
        val titleMaxWidth = (totalWidth - fixedWidth - minLeaderPx).coerceAtLeast(0)
        val titlePlaceable = measurables[1].measure(
            looseConstraints.copy(maxWidth = titleMaxWidth),
        )

        val leaderWidth = (totalWidth - fixedWidth - titlePlaceable.width).coerceAtLeast(0)
        val leaderPlaceable = measurables[2].measure(
            Constraints.fixedWidth(leaderWidth).copy(minHeight = 0, maxHeight = looseConstraints.maxHeight),
        )

        val rowHeight = max(
            thumbPlaceable.height,
            max(titlePlaceable.height, max(leaderPlaceable.height, cityPlaceable.height)),
        ).coerceIn(constraints.minHeight, constraints.maxHeight)

        layout(width = totalWidth, height = rowHeight) {
            var x = 0
            thumbPlaceable.placeRelative(x, (rowHeight - thumbPlaceable.height) / 2)
            x += thumbPlaceable.width + gapPx
            titlePlaceable.placeRelative(x, (rowHeight - titlePlaceable.height) / 2)
            x += titlePlaceable.width + gapPx
            if (leaderWidth > 0) {
                leaderPlaceable.placeRelative(x, (rowHeight - leaderPlaceable.height) / 2)
            }
            val cityX = (totalWidth - cityPlaceable.width).coerceAtLeast(x)
            cityPlaceable.placeRelative(cityX, (rowHeight - cityPlaceable.height) / 2)
        }
    }
}

@Composable
private fun DishThumb(dish: ReviewFoodDish, isAvoid: Boolean) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .background(MaterialTheme.colorScheme.surface, CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            .padding(2.5.dp),
    ) {
        if (dish.thumb != null) {
            AuthenticatedMediaImage(
                path = dish.thumb.thumbUrl,
                mimeTypeHint = dish.thumb.mimeType,
                contentScale = ContentScale.Crop,
                colorFilter = if (isAvoid) MenuGrayscaleFilter else null,
                showsPlaceholderChrome = false,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape),
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.Restaurant,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun DishTitleColumn(
    title: String,
    dish: ReviewFoodDish,
    isAvoid: Boolean,
    isLife: Boolean,
    locale: Locale,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Medium,
                textDecoration = if (isAvoid) TextDecoration.LineThrough else TextDecoration.None,
            ),
            color = if (isAvoid) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = DateText.formatDate(dish.moment.dateKey, includeYear = isLife, locale = locale),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
            )
            dish.perPersonAmount?.let { perPerson ->
                val formatted = CurrencyText.formatCurrency(perPerson, dish.currency)
                val priceLabel = if (dish.peopleCount > 1) {
                    stringResource(R.string.review_food_per_person, formatted)
                } else {
                    formatted
                }
                Text(
                    text = priceLabel,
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
private fun DottedLeaderLine(color: Color, modifier: Modifier = Modifier) {
    Spacer(
        modifier = modifier.drawWithCache {
            val strokePx = 1.dp.toPx()
            val dash = PathEffect.dashPathEffect(floatArrayOf(strokePx, 4.dp.toPx()))
            onDrawBehind {
                val centerY = size.height / 2f
                drawLine(
                    color = color,
                    start = Offset(0f, centerY),
                    end = Offset(size.width, centerY),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                    pathEffect = dash,
                )
            }
        },
    )
}
