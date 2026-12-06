package cn.yokumi.ourtrips.feature.editor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.EditorialDropdownMenu
import cn.yokumi.ourtrips.core.designsystem.EditorialLabeledTextField
import cn.yokumi.ourtrips.core.designsystem.EditorialSecondaryButton
import cn.yokumi.ourtrips.core.designsystem.EditorialSegmentedControl
import cn.yokumi.ourtrips.core.designsystem.EditorialSwitch
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaImage
import cn.yokumi.ourtrips.core.model.CostKind
import cn.yokumi.ourtrips.core.model.CostVerdict
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.core.ui.PlaceKindUi
import java.util.Locale

private const val MAX_PHOTO_PICK_COUNT = 9

/**
 * 记一笔（新建 / 编辑时刻）底部抽屉（对齐 iOS `MomentEditorSheet`）：
 * 支持多图选择与 EXIF 自动回填时间/GPS、新建地点与地图十字准星选点、关联旅程与美食/花费评价。
 */
@Composable
internal fun MomentEditorSheetContent(
    state: MomentDraftUiState,
    places: List<PlaceDTO>,
    trips: List<TripDTO>,
    actions: MomentEditorActions,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var placeMenuExpanded by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = MAX_PHOTO_PICK_COUNT),
    ) { uris ->
        if (uris.isNotEmpty()) {
            actions.onPickPhotos(uris)
        }
    }

    val currencies = remember(state.costCurrency) {
        if (state.costCurrency in EDITOR_CURRENCIES) {
            EDITOR_CURRENCIES
        } else {
            listOf(state.costCurrency) + EDITOR_CURRENCIES
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .testTag("momentEditor.sheet"),
    ) {
        EditorSheetTopBar(
            title = stringResource(
                if (state.isEditing) R.string.moment_editor_title_edit else R.string.moment_editor_title_new,
            ),
            isSaving = state.isSaving,
            saveEnabled = !state.isSaving && !state.isUploading,
            onDismiss = actions.onDismiss,
            onSave = actions.onSave,
            saveButtonTag = "momentEditor.saveButton",
        )

        LazyColumn(
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            state.error?.let { err ->
                item(key = "moment-error") {
                    EditorErrorBanner(message = err.resolve(context))
                }
            }

            state.exifHint?.let { hint ->
                item(key = "moment-exif-hint") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = hint.resolve(context),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // 1. 照片上传区
            item(key = "moment-photos") {
                EditorSectionCard(title = stringResource(R.string.moment_editor_section_photos)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        for (media in state.uploadedMedia) {
                            Box(modifier = Modifier.size(76.dp)) {
                                AuthenticatedMediaImage(
                                    path = media.thumbUrl,
                                    mimeTypeHint = media.mimeType,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(10.dp)),
                                )
                                Surface(
                                    onClick = { actions.onRemoveMedia(media) },
                                    enabled = !state.isSaving,
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.65f),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(20.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = stringResource(R.string.moment_editor_remove_photo),
                                            tint = Color.White,
                                            modifier = Modifier.size(12.dp),
                                        )
                                    }
                                }
                            }
                        }

                        Surface(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            enabled = !state.isSaving && !state.isUploading,
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .size(76.dp)
                                .testTag("momentEditor.addPhoto"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (state.isUploading) {
                                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                } else {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.AddPhotoAlternate,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(22.dp),
                                        )
                                        Text(
                                            text = stringResource(R.string.moment_editor_add_photo),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. 记录内容与时间
            item(key = "moment-content") {
                EditorSectionCard(title = stringResource(R.string.moment_editor_section_content)) {
                    EditorialSegmentedControl(
                        options = listOf(
                            MomentKind.MOMENT to stringResource(R.string.moment_editor_kind_moment),
                            MomentKind.CHECKIN to stringResource(R.string.moment_editor_kind_checkin),
                        ),
                        selected = state.kind,
                        onSelect = { kind -> actions.onUpdate { it.copy(kind = kind) } },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // 多行文字输入
                    Surface(
                        shape = RoundedCornerShape(11.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 92.dp)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            if (state.text.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.moment_editor_text_placeholder),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                            BasicTextField(
                                value = state.text,
                                onValueChange = { value -> actions.onUpdate { it.copy(text = value) } },
                                enabled = !state.isSaving,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("momentEditor.textField"),
                            )
                        }
                    }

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
                                    text = DateText.formatDate(state.dateKey, includeYear = true),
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
                                    text = String.format(Locale.ROOT, "%02d:%02d", state.hour, state.minute),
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
            }

            // 3. 地点与旅程关联
            item(key = "moment-place-trip") {
                EditorSectionCard(title = stringResource(R.string.moment_editor_section_location)) {
                    EditorialSegmentedControl(
                        options = listOf(
                            false to stringResource(R.string.moment_editor_place_existing),
                            true to stringResource(R.string.moment_editor_place_create),
                        ),
                        selected = state.creatingPlace,
                        onSelect = { creating -> actions.onUpdate { it.copy(creatingPlace = creating) } },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (!state.creatingPlace) {
                        val selectedPlaceName = places.firstOrNull { it.id == state.placeId }?.name
                            ?: stringResource(R.string.moment_editor_place_none)
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                shape = RoundedCornerShape(11.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(11.dp))
                                    .clickable(role = Role.Button) { placeMenuExpanded = true },
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Place,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.moment_editor_place_label),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        text = selectedPlaceName,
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
                                expanded = placeMenuExpanded,
                                onDismissRequest = { placeMenuExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(text = stringResource(R.string.moment_editor_place_none)) },
                                    onClick = {
                                        actions.onUpdate { it.copy(placeId = "") }
                                        placeMenuExpanded = false
                                    },
                                )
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
                                            actions.onUpdate { it.copy(placeId = place.id) }
                                            placeMenuExpanded = false
                                        },
                                    )
                                }
                            }
                        }
                    } else {
                        EditorialLabeledTextField(
                            label = stringResource(R.string.moment_editor_new_place_name),
                            value = state.newPlaceName,
                            onValueChange = { v -> actions.onUpdate { it.copy(newPlaceName = v) } },
                            placeholder = stringResource(R.string.moment_editor_new_place_name_hint),
                            enabled = !state.isSaving,
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            for (kind in PlaceKindUi.builtIn) {
                                val selected = state.newPlaceKind == kind
                                Surface(
                                    onClick = { actions.onUpdate { it.copy(newPlaceKind = kind) } },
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
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    ) {
                                        Icon(
                                            imageVector = PlaceKindUi.iconFor(kind),
                                            contentDescription = null,
                                            tint = if (selected) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Text(
                                            text = PlaceKindUi.displayName(kind),
                                            style = MaterialTheme.typography.labelSmall,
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

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            EditorialLabeledTextField(
                                label = stringResource(R.string.moment_editor_lat_label),
                                value = state.newPlaceLat,
                                onValueChange = { v -> actions.onUpdate { it.copy(newPlaceLat = v) } },
                                placeholder = "30.2741",
                                enabled = !state.isSaving,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                            EditorialLabeledTextField(
                                label = stringResource(R.string.moment_editor_lng_label),
                                value = state.newPlaceLng,
                                onValueChange = { v -> actions.onUpdate { it.copy(newPlaceLng = v) } },
                                placeholder = "120.1551",
                                enabled = !state.isSaving,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                        }

                        EditorialSecondaryButton(
                            onClick = actions.onStartMapPick,
                            enabled = !state.isSaving,
                            height = 40.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("momentEditor.pickOnMap"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MyLocation,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.moment_editor_pick_on_map),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                            )
                        }

                        EditorialLabeledTextField(
                            label = stringResource(R.string.moment_editor_new_place_note),
                            value = state.newPlaceNote,
                            onValueChange = { v -> actions.onUpdate { it.copy(newPlaceNote = v) } },
                            placeholder = stringResource(R.string.moment_editor_new_place_note_hint),
                            enabled = !state.isSaving,
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    EditorTripPickerField(
                        trips = trips,
                        selectedTripId = state.tripId,
                        onSelectTripId = { tripId -> actions.onUpdate { it.copy(tripId = tripId) } },
                    )
                }
            }

            // 4. 花费与美食评价
            item(key = "moment-cost") {
                EditorSectionCard(title = stringResource(R.string.moment_editor_section_cost)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.moment_editor_cost_toggle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        EditorialSwitch(
                            checked = state.hasCost,
                            onCheckedChange = { checked -> actions.onUpdate { it.copy(hasCost = checked) } },
                            enabled = !state.isSaving,
                        )
                    }

                    if (state.hasCost) {
                        EditorialSegmentedControl(
                            options = listOf(
                                CostKind.FOOD to stringResource(R.string.moment_editor_cost_food),
                                CostKind.GENERAL to stringResource(R.string.moment_editor_cost_general),
                            ),
                            selected = state.costKind,
                            onSelect = { kind -> actions.onUpdate { it.copy(costKind = kind) } },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        // 评价胶囊（可选，再次点击取消）
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            for (verdict in listOf(CostVerdict.GOOD, CostVerdict.OK, CostVerdict.BAD)) {
                                val selected = state.costVerdict == verdict
                                val labelRes = when (state.costKind) {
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
                                Surface(
                                    onClick = {
                                        actions.onUpdate {
                                            it.copy(costVerdict = if (selected) null else verdict)
                                        }
                                    },
                                    shape = CircleShape,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                ) {
                                    Text(
                                        text = stringResource(labelRes),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }

                        EditorialLabeledTextField(
                            label = stringResource(R.string.moment_editor_cost_items_label),
                            value = state.costItems,
                            onValueChange = { v -> actions.onUpdate { it.copy(costItems = v) } },
                            placeholder = stringResource(R.string.moment_editor_cost_items_hint),
                            enabled = !state.isSaving,
                        )

                        EditorCurrencyChipRow(
                            currencies = currencies,
                            selectedCurrency = state.costCurrency,
                            onSelect = { code -> actions.onUpdate { it.copy(costCurrency = code) } },
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            EditorialLabeledTextField(
                                label = stringResource(R.string.bill_editor_amount_label, state.costCurrency),
                                value = state.costAmount,
                                onValueChange = { input ->
                                    actions.onUpdate { it.copy(costAmount = sanitizeAmountInput(input)) }
                                },
                                placeholder = "0.00",
                                enabled = !state.isSaving,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1.3f),
                            )
                            EditorialLabeledTextField(
                                label = stringResource(R.string.moment_editor_cost_people_label),
                                value = state.costPeople,
                                onValueChange = { input ->
                                    actions.onUpdate { it.copy(costPeople = input.filter { ch -> ch.isDigit() }) }
                                },
                                placeholder = "2",
                                enabled = !state.isSaving,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(0.7f),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        EditorDatePickerDialog(
            initialDateKey = state.dateKey,
            onDismiss = { showDatePicker = false },
            onConfirm = { picked ->
                actions.onUpdate { it.copy(dateKey = picked, occurredAtModified = true) }
            },
        )
    }

    if (showTimePicker) {
        EditorTimePickerDialog(
            initialHour = state.hour,
            initialMinute = state.minute,
            onDismiss = { showTimePicker = false },
            onConfirm = { pickedHour, pickedMinute ->
                actions.onUpdate {
                    it.copy(
                        hour = pickedHour,
                        minute = pickedMinute,
                        occurredAtModified = true,
                    )
                }
            },
        )
    }
}
