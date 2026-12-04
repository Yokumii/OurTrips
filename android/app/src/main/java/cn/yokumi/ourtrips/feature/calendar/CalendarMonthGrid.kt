package cn.yokumi.ourtrips.feature.calendar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.yokumi.ourtrips.core.designsystem.Warn
import cn.yokumi.ourtrips.core.designsystem.YearPaletteDefaultColor
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaImage
import cn.yokumi.ourtrips.core.text.DateText

private val DAY_TILE_SHAPE = RoundedCornerShape(11.dp)
private val BADGE_SHAPE = RoundedCornerShape(3.dp)
private const val DAY_TILE_ASPECT_RATIO = 0.88f

/**
 * 圆角照片月历卡片：顶部周一到周日列头，下方 7 列日期网格。
 * 有照片的日期直接以缩略图铺底并叠加柔和渐变遮罩；支持法定节假日「休/班」徽标与记录指示点。
 */
@Composable
internal fun CalendarMonthGrid(
    slots: List<CalendarGridSlot>,
    selectedDateKey: String?,
    todayKey: String,
    onSelectDate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val weekdays = DateText.weekdayColumnHeaders()

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                for (weekday in weekdays) {
                    Text(
                        text = weekday,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (week in slots.chunked(7)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        for (slot in week) {
                            when (slot) {
                                is CalendarGridSlot.Blank -> {
                                    Spacer(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(DAY_TILE_ASPECT_RATIO),
                                    )
                                }

                                is CalendarGridSlot.Day -> {
                                    CalendarDayTile(
                                        day = slot,
                                        isSelected = selectedDateKey == slot.dateKey,
                                        isToday = slot.dateKey == todayKey,
                                        onClick = { onSelectDate(slot.dateKey) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDayTile(
    day: CalendarGridSlot.Day,
    isSelected: Boolean,
    isToday: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasPhoto = day.thumbMedia != null
    val hasActivity = day.hasActivity
    val tileFill = when {
        hasActivity -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    }
    val borderWidth = when {
        isSelected -> 2.dp
        isToday -> 1.5.dp
        else -> 0.dp
    }
    val borderColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        isToday -> YearPaletteDefaultColor
        else -> Color.Transparent
    }

    Box(
        modifier = modifier
            .aspectRatio(DAY_TILE_ASPECT_RATIO)
            .clip(DAY_TILE_SHAPE)
            .background(tileFill)
            .then(
                if (borderWidth > 0.dp) {
                    Modifier.border(borderWidth, borderColor, DAY_TILE_SHAPE)
                } else {
                    Modifier
                },
            )
            .testTag("calendar.day.${day.dateKey}")
            .semantics { selected = isSelected }
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        if (day.thumbMedia != null) {
            AuthenticatedMediaImage(
                path = day.thumbMedia.thumbUrl,
                mimeTypeHint = day.thumbMedia.mimeType,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.48f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.36f),
                            ),
                        ),
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = day.dayOfMonth.toString(),
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (isToday || hasActivity) FontWeight.Bold else FontWeight.Medium,
                    color = when {
                        hasPhoto -> Color.White
                        hasActivity -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                day.chinaDay?.let { chinaDay ->
                    Text(
                        text = chinaHolidayBadge(chinaDay),
                        fontSize = 8.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier
                            .background(chinaHolidayColor(chinaDay), BADGE_SHAPE)
                            .padding(horizontal = 2.5.dp, vertical = 1.dp),
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            if (hasActivity) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (day.moments.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(4.5.dp)
                                .background(
                                    if (hasPhoto) Color.White else MaterialTheme.colorScheme.primary,
                                    CircleShape,
                                ),
                        )
                    }
                    if (day.bills.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(4.5.dp)
                                .background(Warn, CircleShape),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (day.moments.size > 1) {
                        Text(
                            text = day.moments.size.toString(),
                            fontSize = 9.sp,
                            lineHeight = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = if (hasPhoto) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
