package cn.yokumi.ourtrips.feature.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.EditorialLabeledTextField
import cn.yokumi.ourtrips.core.designsystem.EditorialSegmentedControl
import cn.yokumi.ourtrips.core.model.BillKind
import cn.yokumi.ourtrips.core.model.CreateBillRequest
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.core.ui.BillCategoryUi
import java.util.Locale

/**
 * 账单编辑器底部抽屉（对齐 iOS `BillEditorSheet`）：
 * 支持支出 / 退款切换、多币种与金额输入、内置分类选择、日期时间选择、关联旅程与备注。
 */
@Composable
internal fun BillEditorSheetContent(
    state: BillEditorUiState,
    trips: List<TripDTO>,
    actions: BillEditorActions,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    val initialDateKey = remember(state.defaultDateKey) { state.defaultDateKey ?: DateText.todayKey() }
    val initialHourMinute = remember { DateText.currentLocalHourMinute() }

    var kind by rememberSaveable { mutableStateOf(BillKind.EXPENSE) }
    var currency by rememberSaveable { mutableStateOf("CNY") }
    var amountText by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(BillCategoryUi.builtIn.first()) }
    var dateKey by rememberSaveable(state.defaultDateKey) { mutableStateOf(initialDateKey) }
    var hour by rememberSaveable { mutableIntStateOf(initialHourMinute.first) }
    var minute by rememberSaveable { mutableIntStateOf(initialHourMinute.second) }
    var selectedTripId by rememberSaveable(state.defaultTripId) { mutableStateOf(state.defaultTripId.orEmpty()) }
    var note by rememberSaveable { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    val invalidAmountMessage = stringResource(R.string.bill_editor_invalid_amount)
    val displayError = localError ?: state.error?.resolve(context)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .testTag("billEditor.sheet"),
    ) {
        EditorSheetTopBar(
            title = stringResource(R.string.bill_editor_title),
            isSaving = state.isSaving,
            saveEnabled = !state.isSaving && amountText.trim().isNotEmpty(),
            onDismiss = actions.onDismiss,
            onSave = {
                val parsed = amountText.trim().toDoubleOrNull()
                if (parsed == null || parsed <= 0.0) {
                    localError = invalidAmountMessage
                    return@EditorSheetTopBar
                }
                localError = null
                actions.onSave(
                    CreateBillRequest(
                        tripId = selectedTripId.ifEmpty { null },
                        momentId = null,
                        occurredAt = DateText.formatIsoWithLocalOffset(
                            dateKey = dateKey,
                            hour = hour,
                            minute = minute,
                        ),
                        kind = kind,
                        amount = parsed,
                        currency = currency,
                        category = category,
                        note = note.trim(),
                    ),
                )
            },
            saveButtonTag = "billEditor.saveButton",
        )

        LazyColumn(
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (displayError != null) {
                item(key = "bill-error") {
                    EditorErrorBanner(message = displayError)
                }
            }

            // 金额与类型
            item(key = "bill-amount-section") {
                EditorSectionCard(
                    title = stringResource(R.string.bill_editor_section_amount),
                    contentSpacingDp = 12,
                ) {
                    EditorialSegmentedControl(
                        options = listOf(
                            BillKind.EXPENSE to stringResource(R.string.bill_editor_kind_expense),
                            BillKind.REFUND to stringResource(R.string.bill_editor_kind_refund),
                        ),
                        selected = kind,
                        onSelect = { kind = it },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    EditorCurrencyChipRow(
                        currencies = EDITOR_CURRENCIES,
                        selectedCurrency = currency,
                        onSelect = { currency = it },
                    )

                    EditorialLabeledTextField(
                        label = stringResource(R.string.bill_editor_amount_label, currency),
                        value = amountText,
                        onValueChange = { input ->
                            localError = null
                            amountText = sanitizeAmountInput(input)
                        },
                        placeholder = "0.00",
                        enabled = !state.isSaving,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        fieldModifier = Modifier.testTag("billEditor.amountField"),
                    )
                }
            }

            // 分类与详情
            item(key = "bill-details-section") {
                EditorSectionCard(
                    title = stringResource(R.string.bill_editor_section_details),
                    contentSpacingDp = 12,
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        for (cat in BillCategoryUi.builtIn) {
                            val selected = category == cat
                            Surface(
                                onClick = { category = cat },
                                shape = CircleShape,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Icon(
                                        imageVector = BillCategoryUi.iconFor(cat),
                                        contentDescription = null,
                                        tint = if (selected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = BillCategoryUi.displayName(cat),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // 日期与时间行
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Surface(
                            onClick = { showDatePicker = true },
                            shape = RoundedCornerShape(11.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.weight(1.3f),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CalendarToday,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = DateText.formatDate(dateKey, includeYear = true),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Surface(
                            onClick = { showTimePicker = true },
                            shape = RoundedCornerShape(11.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.weight(0.9f),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AccessTime,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = String.format(Locale.ROOT, "%02d:%02d", hour, minute),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    EditorTripPickerField(
                        trips = trips,
                        selectedTripId = selectedTripId,
                        onSelectTripId = { selectedTripId = it },
                    )

                    EditorialLabeledTextField(
                        label = stringResource(R.string.bill_editor_note_label),
                        value = note,
                        onValueChange = { note = it },
                        placeholder = stringResource(R.string.bill_editor_note_placeholder),
                        enabled = !state.isSaving,
                    )
                }
            }
        }
    }

    if (showDatePicker) {
        EditorDatePickerDialog(
            initialDateKey = dateKey,
            onDismiss = { showDatePicker = false },
            onConfirm = { picked -> dateKey = picked },
        )
    }

    if (showTimePicker) {
        EditorTimePickerDialog(
            initialHour = hour,
            initialMinute = minute,
            onDismiss = { showTimePicker = false },
            onConfirm = { pickedHour, pickedMinute ->
                hour = pickedHour
                minute = pickedMinute
            },
        )
    }
}
