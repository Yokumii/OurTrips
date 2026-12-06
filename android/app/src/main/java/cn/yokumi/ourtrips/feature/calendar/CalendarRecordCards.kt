package cn.yokumi.ourtrips.feature.calendar

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.InitialAvatar
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.BillKind
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.text.CurrencyText
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.core.ui.BillCategoryUi
import cn.yokumi.ourtrips.core.ui.CostChips
import cn.yokumi.ourtrips.core.ui.MediaGrid

/** 日历网格内节假日角标（休 / 班）。 */
@Composable
internal fun chinaHolidayBadge(day: ChinaCalendarDay): String = when (day.kind) {
    ChinaCalendarDayKind.DAY_OFF -> stringResource(R.string.calendar_badge_day_off)
    ChinaCalendarDayKind.WORKDAY -> stringResource(R.string.calendar_badge_workday)
}

/** 节假日名称（支持多节合并，如「中秋、国庆」）。 */
@Composable
internal fun chinaHolidayName(day: ChinaCalendarDay): String {
    val separator = stringResource(R.string.calendar_holiday_separator)
    return day.holidays.map { stringResource(holidayNameRes(it)) }.joinToString(separator)
}

/** 单日标题处展示的完整节假日说明（如「五一假期」「五一调休上班」）。 */
@Composable
internal fun chinaHolidayDescription(day: ChinaCalendarDay): String {
    val name = chinaHolidayName(day)
    return when (day.kind) {
        ChinaCalendarDayKind.DAY_OFF -> stringResource(R.string.calendar_holiday_day_off, name)
        ChinaCalendarDayKind.WORKDAY -> stringResource(R.string.calendar_holiday_workday, name)
    }
}

@Composable
internal fun chinaHolidayColor(day: ChinaCalendarDay): Color = when (day.kind) {
    ChinaCalendarDayKind.DAY_OFF -> OurTripsThemeDefaults.colors.good
    ChinaCalendarDayKind.WORKDAY -> OurTripsThemeDefaults.colors.warn
}

@Composable
internal fun chinaHolidayBadgeFill(day: ChinaCalendarDay): Color = when (day.kind) {
    ChinaCalendarDayKind.DAY_OFF -> OurTripsThemeDefaults.colors.goodFill
    ChinaCalendarDayKind.WORKDAY -> OurTripsThemeDefaults.colors.warnFill
}

@StringRes
private fun holidayNameRes(holiday: ChinaHoliday): Int = when (holiday) {
    ChinaHoliday.NEW_YEAR -> R.string.calendar_holiday_new_year
    ChinaHoliday.SPRING_FESTIVAL -> R.string.calendar_holiday_spring_festival
    ChinaHoliday.QINGMING -> R.string.calendar_holiday_qingming
    ChinaHoliday.LABOR_DAY -> R.string.calendar_holiday_labor_day
    ChinaHoliday.DRAGON_BOAT -> R.string.calendar_holiday_dragon_boat
    ChinaHoliday.MID_AUTUMN -> R.string.calendar_holiday_mid_autumn
    ChinaHoliday.NATIONAL_DAY -> R.string.calendar_holiday_national_day
}

/**
 * 日历单日与月度时间流使用的编辑风时刻卡片；有权限时支持编辑与二次确认删除。
 */
@Composable
internal fun EditorialMomentCard(
    moment: MomentDTO,
    place: PlaceDTO?,
    trip: TripDTO?,
    isOrganization: Boolean,
    onOpenTrip: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenLightbox: (List<MediaDTO>, Int) -> Unit = { _, _ -> },
    canModify: Boolean = false,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            val timeText = DateText.formatTimeHm(moment.occurredAt)
            if (isOrganization || timeText.isNotEmpty() || (canModify && (onEdit != null || onDelete != null))) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isOrganization) {
                        InitialAvatar(
                            name = moment.authorName,
                            hexColor = moment.authorAvatarColor,
                            size = 22.dp,
                        )
                        Text(
                            text = moment.authorName,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (timeText.isNotEmpty()) {
                        Text(
                            text = timeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (canModify && onEdit != null) {
                        IconButton(onClick = onEdit, modifier = Modifier.size(26.dp)) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = stringResource(R.string.moment_edit_action),
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                    if (canModify && onDelete != null) {
                        IconButton(onClick = { confirmDelete = true }, modifier = Modifier.size(26.dp)) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = stringResource(R.string.moment_delete_action),
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }

            if (moment.media.isNotEmpty()) {
                MediaGrid(
                    media = moment.media,
                    onPhotoClick = { index -> onOpenLightbox(moment.media, index) },
                )
            }

            if (moment.kind == MomentKind.CHECKIN && moment.text.isEmpty() && place != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Place,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(R.string.trips_detail_checkin, place.name),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            if (moment.text.isNotEmpty()) {
                Text(
                    text = moment.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            moment.cost?.let { cost ->
                CostChips(cost = cost)
            }

            if (place != null || trip != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    place?.let { targetPlace ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Place,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = targetPlace.name,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    trip?.let { targetTrip ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { onOpenTrip(targetTrip.id) }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Route,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = targetTrip.title,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(text = stringResource(R.string.moment_delete_confirm_title)) },
            text = { Text(text = stringResource(R.string.moment_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.bill_delete_confirm),
                        color = OurTripsThemeDefaults.colors.danger,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(text = stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

/**
 * 日历单日与月度时间流使用的编辑风全宽账单卡片；有权限时支持二次确认删除。
 */
@Composable
internal fun EditorialBillCard(
    bill: BillDTO,
    isOrganization: Boolean,
    modifier: Modifier = Modifier,
    canDelete: Boolean = false,
    onDelete: (() -> Unit)? = null,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    val formattedAmount = CurrencyText.formatCurrency(bill.amount, bill.currency)
    val signedAmount = if (bill.kind == BillKind.REFUND) "+$formattedAmount" else "-$formattedAmount"
    val timeText = DateText.formatTimeHm(bill.occurredAt)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = BillCategoryUi.iconFor(bill.category),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = BillCategoryUi.displayName(bill.category),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = signedAmount,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = if (bill.kind == BillKind.REFUND) {
                        OurTripsThemeDefaults.colors.good
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                )
            }

            if (bill.note.isNotEmpty()) {
                Text(
                    text = bill.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (isOrganization || timeText.isNotEmpty() || (canDelete && onDelete != null)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isOrganization) {
                        InitialAvatar(
                            name = bill.authorName,
                            hexColor = bill.authorAvatarColor,
                            size = 18.dp,
                        )
                        Text(
                            text = bill.authorName,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (timeText.isNotEmpty()) {
                        Text(
                            text = timeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (canDelete && onDelete != null) {
                        IconButton(
                            onClick = { confirmDelete = true },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = stringResource(R.string.bill_delete_action),
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(text = stringResource(R.string.bill_delete_confirm_title)) },
            text = { Text(text = stringResource(R.string.bill_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.bill_delete_confirm),
                        color = OurTripsThemeDefaults.colors.danger,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(text = stringResource(R.string.common_cancel))
                }
            },
        )
    }
}
