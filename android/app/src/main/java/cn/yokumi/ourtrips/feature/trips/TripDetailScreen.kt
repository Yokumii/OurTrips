package cn.yokumi.ourtrips.feature.trips

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.EditorialPrimaryButton
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.SpaceType
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.core.ui.MediaGrid

/**
 * 旅程详情：紧凑暖纸细描边顶栏 + 圆形返回按钮、头部（日期/标题/简介）、照片拼图、四项指标、
 * 按日聊天气泡时间线（时刻气泡靠右、账单气泡靠左）。
 */
@Composable
internal fun TripDetailScreen(
    space: ActiveSpaceState,
    indexes: SnapshotIndexes?,
    tripId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenLightbox: (List<MediaDTO>, Int) -> Unit = { _, _ -> },
    currentUserId: String = "",
    onAddBill: ((String) -> Unit)? = null,
    onDeleteBill: ((String) -> Unit)? = null,
    onEditMoment: ((MomentDTO) -> Unit)? = null,
    onDeleteMoment: ((String) -> Unit)? = null,
    onEditTrip: ((TripDTO) -> Unit)? = null,
    onStartPlayback: ((tripId: String, startIndex: Int, startMomentId: String?) -> Unit)? = null,
) {
    val trip = indexes?.tripsById?.get(tripId)
    val isAdmin = space.snapshot?.space?.isAdmin == true
    val editTripAction: (() -> Unit)? = if (
        trip != null &&
        onEditTrip != null &&
        (isAdmin || (currentUserId.isNotEmpty() && trip.createdBy == currentUserId))
    ) {
        { onEditTrip(trip) }
    } else {
        null
    }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        TripDetailTopBar(
            title = trip?.title ?: stringResource(R.string.trips_detail_deleted_title),
            onBack = onBack,
            onEditTrip = editTripAction,
            onAddBill = if (trip != null && onAddBill != null) {
                { onAddBill(trip.id) }
            } else {
                null
            },
        )

        if (indexes == null || trip == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(36.dp),
                )
                Text(
                    text = stringResource(R.string.trips_detail_deleted_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            return
        }

        TripDetailContent(
            trip = trip,
            space = space,
            indexes = indexes,
            bottomInset = navBottom,
            onOpenLightbox = onOpenLightbox,
            currentUserId = currentUserId,
            onDeleteBill = onDeleteBill,
            onEditMoment = onEditMoment,
            onDeleteMoment = onDeleteMoment,
            onStartPlayback = onStartPlayback,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        )
    }
}

@Composable
private fun TripDetailTopBar(
    title: String,
    onBack: () -> Unit,
    onEditTrip: (() -> Unit)? = null,
    onAddBill: (() -> Unit)? = null,
) {
    val backDesc = stringResource(R.string.trips_detail_back)
    val editTripDesc = stringResource(R.string.trip_editor_title_edit)
    val addBillDesc = stringResource(R.string.user_menu_add_bill)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 16.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                tonalElevation = 0.dp,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = backDesc }
                    .clickable(role = Role.Button, onClick = onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onEditTrip != null) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .semantics { contentDescription = editTripDesc }
                        .clickable(role = Role.Button, onClick = onEditTrip),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            if (onAddBill != null) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .semantics { contentDescription = addBillDesc }
                        .clickable(role = Role.Button, onClick = onAddBill),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ReceiptLong,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }
        }
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun TripDetailContent(
    trip: TripDTO,
    space: ActiveSpaceState,
    indexes: SnapshotIndexes,
    bottomInset: androidx.compose.ui.unit.Dp,
    onOpenLightbox: (List<MediaDTO>, Int) -> Unit,
    currentUserId: String,
    onDeleteBill: ((String) -> Unit)?,
    onEditMoment: ((MomentDTO) -> Unit)?,
    onDeleteMoment: ((String) -> Unit)?,
    onStartPlayback: ((tripId: String, startIndex: Int, startMomentId: String?) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val isOrganization = space.snapshot?.space?.type == SpaceType.ORGANIZATION
    val isAdmin = space.snapshot?.space?.isAdmin == true
    val snapshotBills = space.snapshot?.bills.orEmpty()
    val timeline = remember(trip, indexes, snapshotBills) {
        TripTimeline.build(trip = trip, momentsById = indexes.momentsById, allBills = snapshotBills)
    }
    val stopIndexByMomentId = remember(timeline.moments) {
        timeline.moments.mapIndexed { idx, moment -> moment.id to idx }.toMap()
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 14.dp,
            bottom = 32.dp + bottomInset,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = DateText.formatDateRange(trip.startDate, trip.endDate),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.tertiary,
                )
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
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }

        if (timeline.collage.isNotEmpty()) {
            item(key = "collage") {
                MediaGrid(
                    media = timeline.collage,
                    onPhotoClick = { index -> onOpenLightbox(timeline.collage, index) },
                )
            }
        }

        item(key = "metrics") {
            MetricsGrid(
                trip = trip,
                momentsCount = timeline.moments.size,
                spending = timeline.spending,
            )
        }

        if (timeline.moments.isNotEmpty() && onStartPlayback != null) {
            item(key = "playback-action") {
                EditorialPrimaryButton(
                    onClick = { onStartPlayback(trip.id, 0, null) },
                    height = 42.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tripDetail.playbackButton"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.playback_entry_button),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        if (timeline.days.isEmpty()) {
            item(key = "timeline-empty") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Forum,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                    Text(
                        text = stringResource(R.string.trips_detail_empty_timeline),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            for (day in timeline.days) {
                item(key = "day-${day.dateKey}") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        DayCapsule(dateKey = day.dateKey)
                        for (item in day.items) {
                            when (item) {
                                is TimelineItem.Moment -> {
                                    val canModify = isAdmin ||
                                        (currentUserId.isNotEmpty() && item.moment.authorId == currentUserId)
                                    val stopIdx = stopIndexByMomentId[item.moment.id] ?: 0
                                    MomentBubble(
                                        moment = item.moment,
                                        place = item.moment.placeId?.let { indexes.placesById[it] },
                                        isOrganization = isOrganization,
                                        onOpenLightbox = onOpenLightbox,
                                        canModify = canModify,
                                        onEdit = onEditMoment?.let { edit -> { edit(item.moment) } },
                                        onDelete = onDeleteMoment?.let { delete -> { delete(item.moment.id) } },
                                        onPlayFromHere = onStartPlayback?.let { start ->
                                            { start(trip.id, stopIdx, item.moment.id) }
                                        },
                                    )
                                }

                                is TimelineItem.Bill -> BillBubble(
                                    bill = item.bill,
                                    canDelete =
                                        isAdmin || (currentUserId.isNotEmpty() && item.bill.authorId == currentUserId),
                                    onDelete = onDeleteBill?.let { delete -> { delete(item.bill.id) } },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
