package cn.yokumi.ourtrips.feature.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.EditorialDropdownMenu
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.text.DateText
import java.util.TimeZone

internal val EDITOR_CURRENCIES = listOf("CNY", "USD", "JPY", "EUR", "HKD", "GBP", "KRW")

/** 仅保留数字与单个小数点，最多两位小数。 */
internal fun sanitizeAmountInput(raw: String): String {
    val builder = StringBuilder()
    var hasDot = false
    var fractionDigits = 0
    for (ch in raw) {
        when {
            ch.isDigit() -> {
                if (hasDot) {
                    if (fractionDigits < 2) {
                        builder.append(ch)
                        fractionDigits += 1
                    }
                } else {
                    builder.append(ch)
                }
            }

            ch == '.' && !hasDot -> {
                if (builder.isEmpty()) builder.append('0')
                builder.append('.')
                hasDot = true
            }
        }
    }
    return builder.toString()
}

/** 底部编辑器抽屉统一顶栏：取消 / 居中标题 / 保存。 */
@Composable
internal fun EditorSheetTopBar(
    title: String,
    isSaving: Boolean,
    saveEnabled: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    saveButtonTag: String,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        TextButton(onClick = onDismiss, enabled = !isSaving) {
            Text(
                text = stringResource(R.string.common_cancel),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onSave,
            enabled = saveEnabled,
            modifier = Modifier.testTag(saveButtonTag),
        ) {
            Text(
                text = stringResource(if (isSaving) R.string.common_saving else R.string.common_save),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** 编辑器区块卡片：顶部小标题 + 暖纸圆角容器。 */
@Composable
internal fun EditorSectionCard(
    title: String,
    modifier: Modifier = Modifier,
    contentSpacingDp: Int = 10,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(contentSpacingDp.dp),
                modifier = Modifier.padding(14.dp),
                content = content,
            )
        }
    }
}

/** 编辑器内联错误提示条。 */
@Composable
internal fun EditorErrorBanner(message: String, modifier: Modifier = Modifier) {
    val colors = OurTripsThemeDefaults.colors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.dp, colors.danger.copy(alpha = 0.25f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = colors.danger,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

/** 编辑器内联正向反馈提示条。 */
@Composable
internal fun EditorFeedbackBanner(message: String, modifier: Modifier = Modifier) {
    val colors = OurTripsThemeDefaults.colors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.goodFill.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, colors.good.copy(alpha = 0.25f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = colors.good,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

/** 水平滚动币种胶囊选择行。 */
@Composable
internal fun EditorCurrencyChipRow(
    currencies: List<String>,
    selectedCurrency: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
    ) {
        for (code in currencies) {
            val selected = selectedCurrency == code
            Surface(
                onClick = { onSelect(code) },
                shape = CircleShape,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
            ) {
                Text(
                    text = code,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/** 关联旅程下拉选择行（账单与时刻编辑器共用）。 */
@Composable
internal fun EditorTripPickerField(
    trips: List<TripDTO>,
    selectedTripId: String,
    onSelectTripId: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedTripTitle = trips.firstOrNull { it.id == selectedTripId }?.title
        ?: stringResource(R.string.bill_editor_trip_auto)

    Box(modifier = modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(11.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(11.dp))
                .clickable(role = Role.Button) { expanded = true },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Route,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.bill_editor_trip_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = selectedTripTitle,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        EditorialDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(R.string.bill_editor_trip_auto),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                onClick = {
                    onSelectTripId("")
                    expanded = false
                },
            )
            for (trip in trips) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = trip.title,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    onClick = {
                        onSelectTripId(trip.id)
                        expanded = false
                    },
                )
            }
        }
    }
}

/** 编辑器统一日期选择弹窗。 */
@Composable
internal fun EditorDatePickerDialog(
    initialDateKey: String,
    onDismiss: () -> Unit,
    onConfirm: (dateKey: String) -> Unit,
) {
    val initialMillis = DateText.parseDateKeyEpochDay(initialDateKey)?.times(86_400_000L)
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val picked = DateText.todayKey(timeZone = TimeZone.getTimeZone("GMT"), nowMillis = millis)
                        onConfirm(picked)
                    }
                    onDismiss()
                },
            ) {
                Text(text = stringResource(R.string.common_done))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.common_cancel))
            }
        },
    ) {
        DatePicker(state = datePickerState)
    }
}

/** 编辑器统一 24 小时制时间选择弹窗。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditorTimePickerDialog(
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (hour: Int, minute: Int) -> Unit,
) {
    val timePickerState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = true,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.bill_editor_time_title)) },
        text = { TimePicker(state = timePickerState) },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(timePickerState.hour, timePickerState.minute)
                    onDismiss()
                },
            ) {
                Text(text = stringResource(R.string.common_done))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.common_cancel))
            }
        },
    )
}
