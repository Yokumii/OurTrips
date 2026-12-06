package cn.yokumi.ourtrips.feature.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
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
import cn.yokumi.ourtrips.core.designsystem.EditorialLabeledTextField
import cn.yokumi.ourtrips.core.designsystem.EditorialSecondaryButton
import cn.yokumi.ourtrips.core.designsystem.EditorialSegmentedControl
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.designsystem.YearPaletteHex
import cn.yokumi.ourtrips.core.designsystem.parseHexColor
import cn.yokumi.ourtrips.core.model.CreateTripRequest
import cn.yokumi.ourtrips.core.model.PatchField
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.RouteMode
import cn.yokumi.ourtrips.core.model.StraightLeg
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.model.UpdateTripRequest
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.core.ui.tripColorHex
import java.util.TimeZone

private enum class TripDateField { START, END }

private const val LEG_SAVER_SEPARATOR = "\u001F"

private val StraightLegsSaver = listSaver<List<StraightLeg>, String>(
    save = { legs ->
        legs.map { leg ->
            listOf(leg.from, leg.to, leg.mode.name).joinToString(LEG_SAVER_SEPARATOR)
        }
    },
    restore = { encoded ->
        encoded.mapNotNull { row ->
            val parts = row.split(LEG_SAVER_SEPARATOR)
            if (parts.size != 3) return@mapNotNull null
            val mode = runCatching { RouteMode.valueOf(parts[2]) }.getOrDefault(RouteMode.PLANE)
            normalizeStraightLeg(StraightLeg(from = parts[0], to = parts[1], mode = mode))
        }
    },
)

/**
 * 旅程编辑器底部抽屉（对齐 iOS `TripEditorSheet`）：
 * 支持基本信息、起止日期、路线主题色、途经站点顺序编排、特殊交通段（飞机/铁路/轮渡）及删除旅程。
 */
@Composable
internal fun TripEditorSheetContent(
    state: TripEditorUiState,
    places: List<PlaceDTO>,
    availableYears: List<Int>,
    canDelete: Boolean,
    actions: TripEditorActions,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = OurTripsThemeDefaults.colors
    val editing = state.editingTrip
    val tripKey = editing?.id ?: "new"
    val today = remember { DateText.todayKey() }

    var title by rememberSaveable(tripKey) { mutableStateOf(editing?.title.orEmpty()) }
    var startDate by rememberSaveable(tripKey) { mutableStateOf(editing?.startDate ?: today) }
    var endDate by rememberSaveable(tripKey) { mutableStateOf(editing?.endDate ?: today) }
    var description by rememberSaveable(tripKey) { mutableStateOf(editing?.description.orEmpty()) }
    var colorHex by rememberSaveable(tripKey) {
        mutableStateOf(
            if (editing != null) tripColorHex(editing, availableYears) else YearPaletteHex.first(),
        )
    }
    var colorDirty by rememberSaveable(tripKey) { mutableStateOf(false) }
    var waypoints by rememberSaveable(tripKey) { mutableStateOf(editing?.waypoints.orEmpty()) }
    var straightLegs by rememberSaveable(tripKey, stateSaver = StraightLegsSaver) {
        mutableStateOf(editing?.straightLegs.orEmpty().map(::normalizeStraightLeg))
    }

    var localError by remember { mutableStateOf<String?>(null) }
    var pickingDateField by remember { mutableStateOf<TripDateField?>(null) }
    var waypointAddMenuExpanded by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val placesById = remember(places) { places.associateBy { it.id } }
    val dateRangeErrorMsg = stringResource(R.string.trip_editor_invalid_dates)
    val samePlaceLegErrorMsg = stringResource(R.string.trip_editor_invalid_leg_same_place)
    val displayError = localError ?: state.error?.resolve(context)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .testTag("tripEditor.sheet"),
    ) {
        // 顶栏：取消 / 标题 / 保存
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            TextButton(onClick = actions.onDismiss, enabled = !state.isSaving) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = stringResource(
                    if (state.isEditing) R.string.trip_editor_title_edit else R.string.trip_editor_title_new,
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    val trimmedTitle = title.trim()
                    if (trimmedTitle.isEmpty()) return@TextButton
                    if (endDate < startDate) {
                        localError = dateRangeErrorMsg
                        return@TextButton
                    }
                    val normalizedLegs = straightLegs.map(::normalizeStraightLeg)
                    if (normalizedLegs.any { it.from == it.to }) {
                        localError = samePlaceLegErrorMsg
                        return@TextButton
                    }
                    localError = null
                    if (editing != null) {
                        actions.onUpdate(
                            editing.id,
                            buildTripUpdateRequest(
                                existing = editing,
                                title = trimmedTitle,
                                startDate = startDate,
                                endDate = endDate,
                                description = description.trim(),
                                colorHex = colorHex,
                                colorDirty = colorDirty,
                                straightLegs = normalizedLegs,
                                waypoints = waypoints,
                            ),
                        )
                    } else {
                        actions.onCreate(
                            CreateTripRequest(
                                title = trimmedTitle,
                                startDate = startDate,
                                endDate = endDate,
                                description = description.trim(),
                                color = colorHex,
                                straightLegs = normalizedLegs,
                                waypoints = waypoints,
                            ),
                        )
                    }
                },
                enabled = !state.isSaving && title.trim().isNotEmpty(),
                modifier = Modifier.testTag("tripEditor.saveButton"),
            ) {
                Text(
                    text = if (state.isSaving) {
                        stringResource(R.string.space_settings_saving)
                    } else {
                        stringResource(R.string.bill_editor_save)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (displayError != null) {
                item(key = "trip-error") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.dp, colors.danger.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = displayError,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.danger,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            // 1. 基本信息
            item(key = "trip-basic") {
                TripSectionCard(title = stringResource(R.string.trip_editor_section_basic)) {
                    EditorialLabeledTextField(
                        label = stringResource(R.string.trip_editor_name_label),
                        value = title,
                        onValueChange = { title = it },
                        placeholder = stringResource(R.string.trip_editor_name_hint),
                        enabled = !state.isSaving,
                        fieldModifier = Modifier.testTag("tripEditor.titleField"),
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        TripDateChip(
                            label = stringResource(R.string.trip_editor_start_date),
                            dateKey = startDate,
                            onClick = { pickingDateField = TripDateField.START },
                            modifier = Modifier.weight(1f),
                        )
                        TripDateChip(
                            label = stringResource(R.string.trip_editor_end_date),
                            dateKey = endDate,
                            onClick = { pickingDateField = TripDateField.END },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    EditorialLabeledTextField(
                        label = stringResource(R.string.trip_editor_desc_label),
                        value = description,
                        onValueChange = { description = it },
                        placeholder = stringResource(R.string.trip_editor_desc_hint),
                        enabled = !state.isSaving,
                    )
                }
            }

            // 2. 路线主题色
            item(key = "trip-color") {
                TripSectionCard(title = stringResource(R.string.trip_editor_section_color)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 4.dp),
                    ) {
                        for (hex in YearPaletteHex) {
                            val selected = colorHex.equals(hex, ignoreCase = true)
                            val swatchColor = parseHexColor(hex, fallback = MaterialTheme.colorScheme.primary)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .border(
                                        width = if (selected) 2.dp else 0.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else swatchColor,
                                        shape = CircleShape,
                                    )
                                    .clickable(role = Role.RadioButton) {
                                        colorHex = hex
                                        colorDirty = true
                                    },
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .background(swatchColor, CircleShape),
                                )
                            }
                        }
                    }
                }
            }

            // 3. 途经站点顺序（可选）
            if (places.isNotEmpty()) {
                item(key = "trip-waypoints") {
                    TripSectionCard(title = stringResource(R.string.trip_editor_section_waypoints)) {
                        if (waypoints.isEmpty()) {
                            Text(
                                text = stringResource(R.string.trip_editor_waypoints_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            waypoints.forEachIndexed { index, placeId ->
                                val placeName = placesById[placeId]?.name ?: placeId
                                if (index > 0) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "${index + 1}.",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = MaterialTheme.colorScheme.tertiary,
                                    )
                                    Text(
                                        text = placeName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(
                                        onClick = { waypoints = moveWaypoint(waypoints, index, -1) },
                                        enabled = index > 0 && !state.isSaving,
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.ArrowUpward,
                                            contentDescription = stringResource(R.string.trip_editor_move_up),
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = { waypoints = moveWaypoint(waypoints, index, +1) },
                                        enabled = index < waypoints.lastIndex && !state.isSaving,
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.ArrowDownward,
                                            contentDescription = stringResource(R.string.trip_editor_move_down),
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = { waypoints = waypoints.filterIndexed { i, _ -> i != index } },
                                        enabled = !state.isSaving,
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = stringResource(R.string.trip_editor_remove_stop),
                                            tint = colors.danger,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                            }
                        }

                        Box(modifier = Modifier.fillMaxWidth()) {
                            EditorialSecondaryButton(
                                onClick = { waypointAddMenuExpanded = true },
                                enabled = !state.isSaving,
                                height = 38.dp,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AddCircleOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.trip_editor_add_waypoint),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                            }

                            EditorialDropdownMenu(
                                expanded = waypointAddMenuExpanded,
                                onDismissRequest = { waypointAddMenuExpanded = false },
                            ) {
                                for (place in places) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = place.name,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        onClick = {
                                            waypoints = waypoints + place.id
                                            waypointAddMenuExpanded = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. 特殊交通段（飞机 / 铁路 / 轮渡）
            if (places.size >= 2) {
                item(key = "trip-legs") {
                    TripSectionCard(title = stringResource(R.string.trip_editor_section_legs)) {
                        straightLegs.forEachIndexed { index, leg ->
                            if (index > 0) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                            StraightLegEditorRow(
                                leg = leg,
                                places = places,
                                placesById = placesById,
                                enabled = !state.isSaving,
                                onChange = { updated ->
                                    localError = null
                                    straightLegs = straightLegs.mapIndexed { i, item ->
                                        if (i == index) normalizeStraightLeg(updated) else item
                                    }
                                },
                                onRemove = {
                                    localError = null
                                    straightLegs = straightLegs.filterIndexed { i, _ -> i != index }
                                },
                            )
                        }

                        EditorialSecondaryButton(
                            onClick = {
                                straightLegs = straightLegs + StraightLeg(
                                    from = places[0].id,
                                    to = places[1].id,
                                    mode = RouteMode.PLANE,
                                )
                            },
                            enabled = !state.isSaving,
                            height = 38.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AddCircleOutline,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.trip_editor_add_leg),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            // 5. 删除旅程（仅编辑且有权限时）
            if (editing != null && canDelete) {
                item(key = "trip-delete") {
                    Surface(
                        onClick = { confirmDelete = true },
                        enabled = !state.isSaving,
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.dp, colors.danger.copy(alpha = 0.28f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = null,
                                tint = colors.danger,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.trip_delete_action),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.danger,
                            )
                        }
                    }
                }
            }
        }
    }

    pickingDateField?.let { field ->
        val currentKey = if (field == TripDateField.START) startDate else endDate
        val initialMillis = DateText.parseDateKeyEpochDay(currentKey)?.times(86_400_000L)
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { pickingDateField = null },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val picked = DateText.todayKey(timeZone = TimeZone.getTimeZone("GMT"), nowMillis = millis)
                            if (field == TripDateField.START) {
                                startDate = picked
                                if (endDate < picked) endDate = picked
                            } else {
                                endDate = picked
                            }
                            localError = null
                        }
                        pickingDateField = null
                    },
                ) {
                    Text(text = stringResource(R.string.map_settings_done))
                }
            },
            dismissButton = {
                TextButton(onClick = { pickingDateField = null }) {
                    Text(text = stringResource(R.string.common_cancel))
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (confirmDelete && editing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(text = stringResource(R.string.trip_delete_confirm_title)) },
            text = { Text(text = stringResource(R.string.trip_delete_confirm_body, editing.title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        actions.onDelete(editing.id)
                    },
                ) {
                    Text(
                        text = stringResource(R.string.bill_delete_confirm),
                        color = colors.danger,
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

@Composable
private fun TripSectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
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
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(14.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun TripDateChip(label: String, dateKey: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(11.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.CalendarToday,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = dateKey,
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
}

@Composable
private fun StraightLegEditorRow(
    leg: StraightLeg,
    places: List<PlaceDTO>,
    placesById: Map<String, PlaceDTO>,
    enabled: Boolean,
    onChange: (StraightLeg) -> Unit,
    onRemove: () -> Unit,
) {
    val colors = OurTripsThemeDefaults.colors
    var fromExpanded by remember { mutableStateOf(false) }
    var toExpanded by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                Surface(
                    onClick = { if (enabled) fromExpanded = true },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = placesById[leg.from]?.name ?: leg.from,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                EditorialDropdownMenu(expanded = fromExpanded, onDismissRequest = { fromExpanded = false }) {
                    for (place in places) {
                        DropdownMenuItem(
                            text = { Text(text = place.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            onClick = {
                                onChange(leg.copy(from = place.id))
                                fromExpanded = false
                            },
                        )
                    }
                }
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(15.dp),
            )

            Box(modifier = Modifier.weight(1f)) {
                Surface(
                    onClick = { if (enabled) toExpanded = true },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = placesById[leg.to]?.name ?: leg.to,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                EditorialDropdownMenu(expanded = toExpanded, onDismissRequest = { toExpanded = false }) {
                    for (place in places) {
                        DropdownMenuItem(
                            text = { Text(text = place.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            onClick = {
                                onChange(leg.copy(to = place.id))
                                toExpanded = false
                            },
                        )
                    }
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            EditorialSegmentedControl(
                options = listOf(
                    RouteMode.PLANE to stringResource(R.string.trip_editor_mode_plane),
                    RouteMode.TRAIN to stringResource(R.string.trip_editor_mode_train),
                    RouteMode.FERRY to stringResource(R.string.trip_editor_mode_ferry),
                ),
                selected = if (leg.mode == RouteMode.CAR) RouteMode.PLANE else leg.mode,
                onSelect = { mode -> onChange(leg.copy(mode = mode)) },
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onRemove,
                enabled = enabled,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = stringResource(R.string.trip_editor_remove_leg),
                    tint = colors.danger,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** 将列表中 [index] 位置的元素按 [delta]（-1 上移 / +1 下移）调换顺序。 */
internal fun moveWaypoint(list: List<String>, index: Int, delta: Int): List<String> {
    val target = index + delta
    if (index !in list.indices || target !in list.indices) return list
    val mutable = list.toMutableList()
    val item = mutable.removeAt(index)
    mutable.add(target, item)
    return mutable
}

/** 后端特殊交通段仅允许 plane / train / ferry，自动将非法 CAR 归一为 PLANE。 */
internal fun normalizeStraightLeg(leg: StraightLeg): StraightLeg =
    if (leg.mode == RouteMode.CAR) leg.copy(mode = RouteMode.PLANE) else leg

/** 对比原旅程字段生成最小化的三态 PATCH 载荷，未修改的字段保持 [PatchField.Unchanged]。 */
internal fun buildTripUpdateRequest(
    existing: TripDTO,
    title: String,
    startDate: String,
    endDate: String,
    description: String,
    colorHex: String,
    colorDirty: Boolean,
    straightLegs: List<StraightLeg>,
    waypoints: List<String>,
): UpdateTripRequest = UpdateTripRequest(
    title = if (title != existing.title) PatchField.Value(title) else PatchField.Unchanged,
    startDate = if (startDate != existing.startDate) PatchField.Value(startDate) else PatchField.Unchanged,
    endDate = if (endDate != existing.endDate) PatchField.Value(endDate) else PatchField.Unchanged,
    description = if (description != existing.description) PatchField.Value(description) else PatchField.Unchanged,
    color = if (colorDirty && colorHex != existing.color) PatchField.Value(colorHex) else PatchField.Unchanged,
    straightLegs = if (straightLegs != existing.straightLegs) {
        PatchField.Value(straightLegs)
    } else {
        PatchField.Unchanged
    },
    waypoints = if (waypoints != existing.waypoints) PatchField.Value(waypoints) else PatchField.Unchanged,
)
