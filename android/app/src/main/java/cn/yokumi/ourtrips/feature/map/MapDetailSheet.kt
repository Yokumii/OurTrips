package cn.yokumi.ourtrips.feature.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Forum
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.EditorialPrimaryButton
import cn.yokumi.ourtrips.core.designsystem.EditorialSecondaryButton
import cn.yokumi.ourtrips.core.designsystem.InitialAvatar
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.geo.GeoMath
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.spending.SpendingTotal
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.core.text.CurrencyText
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.core.ui.CostChips
import cn.yokumi.ourtrips.core.ui.MediaGrid
import cn.yokumi.ourtrips.core.ui.PlaceKindUi

/**
 * 地图底部抽屉 — 地点详情内容（对齐 iOS `PlaceDetailView`）：
 * 展示地点分类徽章、省市区域、记录数、备注、经纬度坐标与按时间倒序排列的时刻卡片流。
 */
@Composable
internal fun PlaceDetailSheetContent(
    detail: PlaceDetailData,
    indexes: SnapshotIndexes,
    isOrganization: Boolean,
    onSelectTrip: (String) -> Unit,
    onOpenLightbox: (List<MediaDTO>, Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    isAdmin: Boolean = false,
    currentUserId: String = "",
    onAddMomentAtPlace: ((String) -> Unit)? = null,
    onDeletePlace: ((String) -> Unit)? = null,
    onEditMoment: ((MomentDTO) -> Unit)? = null,
    onDeleteMoment: ((String) -> Unit)? = null,
) {
    val place = detail.place
    val canDeletePlace = onDeletePlace != null &&
        (isAdmin || (currentUserId.isNotEmpty() && place.createdBy == currentUserId))
    var confirmDeletePlace by remember { mutableStateOf(false) }
    LazyColumn(
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .testTag("map.placeDetailSheet"),
    ) {
        item(key = "place-header") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    PlaceKindBadge(rawKind = place.kind)
                    if (place.regionText.isNotEmpty()) {
                        Text(
                            text = place.regionText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    Text(
                        text = stringResource(R.string.map_place_moments_count, detail.moments.size),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 1,
                    )
                    Spacer(Modifier.weight(1f))
                    SheetCloseButton(
                        contentDescription = stringResource(R.string.map_detail_close),
                        onClick = onDismiss,
                    )
                }

                Text(
                    text = place.name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                if (place.note.isNotEmpty()) {
                    Text(
                        text = place.note,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Text(
                    text = GeoMath.formatCoordinate(place.latitude, place.longitude),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.tertiary,
                )

                if (onAddMomentAtPlace != null || canDeletePlace) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                    ) {
                        if (onAddMomentAtPlace != null) {
                            EditorialPrimaryButton(
                                onClick = { onAddMomentAtPlace(place.id) },
                                height = 42.dp,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.map_place_add_moment),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        if (canDeletePlace) {
                            Surface(
                                onClick = { confirmDeletePlace = true },
                                shape = RoundedCornerShape(13.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, OurTripsThemeDefaults.colors.danger.copy(alpha = 0.32f)),
                                modifier = Modifier.size(42.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = stringResource(R.string.place_delete_action),
                                        tint = OurTripsThemeDefaults.colors.danger,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (detail.moments.isEmpty()) {
            item(key = "place-empty") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Place,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = stringResource(R.string.map_place_empty_moments),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(items = detail.moments, key = { "place-moment-${it.id}" }) { moment ->
                val canModify = isAdmin || (currentUserId.isNotEmpty() && moment.authorId == currentUserId)
                MapSheetMomentCard(
                    moment = moment,
                    place = null,
                    trip = moment.tripId?.let { indexes.tripsById[it] },
                    isOrganization = isOrganization,
                    onSelectPlace = {},
                    onSelectTrip = onSelectTrip,
                    onOpenLightbox = onOpenLightbox,
                    canModify = canModify,
                    onEdit = onEditMoment?.let { edit -> { edit(moment) } },
                    onDelete = onDeleteMoment?.let { delete -> { delete(moment.id) } },
                )
            }
        }
    }

    if (confirmDeletePlace && onDeletePlace != null) {
        AlertDialog(
            onDismissRequest = { confirmDeletePlace = false },
            title = { Text(text = stringResource(R.string.place_delete_confirm_title)) },
            text = { Text(text = stringResource(R.string.place_delete_confirm_body, place.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDeletePlace = false
                        onDeletePlace(place.id)
                    },
                ) {
                    Text(
                        text = stringResource(R.string.place_delete_confirm),
                        color = OurTripsThemeDefaults.colors.danger,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeletePlace = false }) {
                    Text(text = stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

/**
 * 地图底部抽屉 — 旅程摘要与时刻流内容：
 * 展示日期、标题、简介、完整旅程直达按钮、照片拼图、核心指标、沿途站点快捷切换与时刻记录列表。
 */
@Composable
internal fun MapTripDetailSheetContent(
    detail: MapTripDetailData,
    indexes: SnapshotIndexes,
    isOrganization: Boolean,
    onOpenFullTrip: (String) -> Unit,
    onSelectPlace: (String) -> Unit,
    onOpenLightbox: (List<MediaDTO>, Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    isAdmin: Boolean = false,
    currentUserId: String = "",
    onEditMoment: ((MomentDTO) -> Unit)? = null,
    onDeleteMoment: ((String) -> Unit)? = null,
    onStartPlayback: ((tripId: String, startIndex: Int, startMomentId: String?) -> Unit)? = null,
) {
    val trip = detail.trip
    val stopIndexByMomentId = remember(detail.moments) {
        detail.moments.mapIndexed { idx, moment -> moment.id to idx }.toMap()
    }
    LazyColumn(
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .testTag("map.tripDetailSheet"),
    ) {
        item(key = "trip-header") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = DateText.formatDateRange(trip.startDate, trip.endDate),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f),
                    )
                    SheetCloseButton(
                        contentDescription = stringResource(R.string.map_detail_close),
                        onClick = onDismiss,
                    )
                }

                Text(
                    text = trip.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                if (trip.description.isNotEmpty()) {
                    Text(
                        text = trip.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (detail.moments.isNotEmpty() && onStartPlayback != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                    ) {
                        EditorialPrimaryButton(
                            onClick = { onStartPlayback(trip.id, 0, null) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("map.tripDetail.playback"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = stringResource(R.string.playback_entry_button),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        EditorialSecondaryButton(
                            onClick = { onOpenFullTrip(trip.id) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("map.tripDetail.openFull"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Route,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = stringResource(R.string.map_trip_open_full),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                } else {
                    EditorialPrimaryButton(
                        onClick = { onOpenFullTrip(trip.id) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .testTag("map.tripDetail.openFull"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Route,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.map_trip_open_full),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        if (detail.collage.isNotEmpty()) {
            item(key = "trip-collage") {
                MediaGrid(
                    media = detail.collage,
                    onPhotoClick = { index -> onOpenLightbox(detail.collage, index) },
                )
            }
        }

        item(key = "trip-metrics") {
            MapTripMetricsStrip(
                trip = trip,
                momentsCount = detail.moments.size,
                spending = detail.spending,
            )
        }

        if (detail.stops.isNotEmpty()) {
            item(key = "trip-stops") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.map_trip_stops_title, detail.stops.size),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        for (stop in detail.stops) {
                            Surface(
                                onClick = { onSelectPlace(stop.id) },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Icon(
                                        imageVector = PlaceKindUi.iconFor(stop.kind),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = stop.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (detail.moments.isEmpty()) {
            item(key = "trip-empty") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Forum,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(26.dp),
                    )
                    Text(
                        text = stringResource(R.string.trips_detail_empty_timeline),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(items = detail.moments, key = { "trip-moment-${it.id}" }) { moment ->
                val canModify = isAdmin || (currentUserId.isNotEmpty() && moment.authorId == currentUserId)
                val stopIdx = stopIndexByMomentId[moment.id] ?: 0
                MapSheetMomentCard(
                    moment = moment,
                    place = moment.placeId?.let { indexes.placesById[it] },
                    trip = null,
                    isOrganization = isOrganization,
                    onSelectPlace = onSelectPlace,
                    onSelectTrip = {},
                    onOpenLightbox = onOpenLightbox,
                    canModify = canModify,
                    onEdit = onEditMoment?.let { edit -> { edit(moment) } },
                    onDelete = onDeleteMoment?.let { delete -> { delete(moment.id) } },
                    onPlayFromHere = onStartPlayback?.let { start -> { start(trip.id, stopIdx, moment.id) } },
                )
            }
        }
    }
}

@Composable
private fun PlaceKindBadge(rawKind: String) {
    Surface(
        shape = CircleShape,
        color = PlaceKindUi.badgeColor(rawKind),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        ) {
            Icon(
                imageVector = PlaceKindUi.iconFor(rawKind),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = PlaceKindUi.displayName(rawKind),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SheetCloseButton(contentDescription: String, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        tonalElevation = 0.dp,
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .semantics { this.contentDescription = contentDescription }
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("map.detailSheet.close"),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun MapTripMetricsStrip(trip: TripDTO, momentsCount: Int, spending: List<SpendingTotal>) {
    val items = buildList {
        add(
            Triple(
                trip.dayCount.toString(),
                stringResource(R.string.trips_unit_days),
                stringResource(R.string.trips_metric_places, trip.placeIds.size),
            ),
        )
        add(
            Triple(
                momentsCount.toString(),
                stringResource(R.string.trips_unit_moments),
                stringResource(R.string.trips_metric_photos, trip.photoCount),
            ),
        )
        if (trip.totalKm > 0) {
            add(
                Triple(
                    trip.totalKm.toInt().toString(),
                    "km",
                    if (trip.drivingKm > 0) {
                        stringResource(R.string.trips_metric_driving, trip.drivingKm.toInt())
                    } else {
                        stringResource(R.string.trips_metric_total_km)
                    },
                ),
            )
        }
        spending.firstOrNull { it.total > 0 }?.let { spend ->
            add(
                Triple(
                    CurrencyText.formatCurrency(spend.total, spend.currency),
                    "",
                    if (spending.size > 1) {
                        stringResource(R.string.trips_metric_currencies, spending.size)
                    } else {
                        stringResource(R.string.trips_metric_spend)
                    },
                ),
            )
        }
    }

    Surface(
        shape = RoundedCornerShape(15.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(modifier = Modifier.padding(vertical = 10.dp)) {
            items.forEachIndexed { index, (value, unit, note) ->
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = value,
                            style = MaterialTheme.typography.titleSmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        if (unit.isNotEmpty()) {
                            Text(
                                text = unit,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = note,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                if (index < items.size - 1) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant),
                    )
                }
            }
        }
    }
}

@Composable
private fun MapSheetMomentCard(
    moment: MomentDTO,
    place: PlaceDTO?,
    trip: TripDTO?,
    isOrganization: Boolean,
    onSelectPlace: (String) -> Unit,
    onSelectTrip: (String) -> Unit,
    onOpenLightbox: (List<MediaDTO>, Int) -> Unit,
    canModify: Boolean = false,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onPlayFromHere: (() -> Unit)? = null,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            val dateText = DateText.formatDate(moment.dateKey)
            val timeText = DateText.formatTimeHm(moment.occurredAt)
            val timestamp = if (timeText.isNotEmpty()) "$dateText · $timeText" else dateText

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (isOrganization) {
                    InitialAvatar(
                        name = moment.authorName,
                        hexColor = moment.authorAvatarColor,
                        size = 20.dp,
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
                Text(
                    text = timestamp,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                if (onPlayFromHere != null) {
                    IconButton(onClick = onPlayFromHere, modifier = Modifier.size(26.dp)) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = stringResource(R.string.playback_play_from_here),
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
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

            if (moment.media.isNotEmpty()) {
                MediaGrid(
                    media = moment.media,
                    onPhotoClick = { index -> onOpenLightbox(moment.media, index) },
                )
            }

            if (moment.kind == MomentKind.CHECKIN && moment.text.isEmpty()) {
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
                        text = if (place != null) {
                            stringResource(R.string.trips_detail_checkin, place.name)
                        } else {
                            stringResource(R.string.map_place_checkin_label)
                        },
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
                    place?.let { currentPlace ->
                        Surface(
                            onClick = { onSelectPlace(currentPlace.id) },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Place,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = currentPlace.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    trip?.let { linkedTrip ->
                        Surface(
                            onClick = { onSelectTrip(linkedTrip.id) },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Route,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = linkedTrip.title,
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
