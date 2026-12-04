package cn.yokumi.ourtrips.feature.trips

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.model.SpaceType
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.core.ui.MediaGrid

/**
 * 旅程详情：头部（日期/标题/简介）、照片拼图、四项指标、按日聊天气泡时间线
 * （时刻气泡靠右、账单气泡靠左）。编辑/删除/回放/路线规划等写操作随对应功能迁移。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TripDetailScreen(
    space: ActiveSpaceState,
    indexes: SnapshotIndexes?,
    tripId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val trip = indexes?.tripsById?.get(tripId)
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = trip?.title ?: stringResource(R.string.trips_detail_deleted_title),
                        maxLines = 1,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.trips_detail_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        if (indexes == null || trip == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(36.dp),
                )
                Text(
                    text = stringResource(R.string.trips_detail_deleted_title),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            return@Scaffold
        }

        TripDetailContent(
            trip = trip,
            space = space,
            indexes = indexes,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        )
    }
}

@Composable
private fun TripDetailContent(
    trip: TripDTO,
    space: ActiveSpaceState,
    indexes: SnapshotIndexes,
    modifier: Modifier = Modifier,
) {
    val isOrganization = space.snapshot?.space?.type == SpaceType.ORGANIZATION
    val snapshotBills = space.snapshot?.bills.orEmpty()
    val timeline = remember(trip, indexes, snapshotBills) {
        TripTimeline.build(trip = trip, momentsById = indexes.momentsById, allBills = snapshotBills)
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 10.dp,
            bottom = 32.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = DateText.formatDateRange(trip.startDate, trip.endDate),
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = trip.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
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
                MediaGrid(media = timeline.collage)
            }
        }

        item(key = "metrics") {
            MetricsGrid(
                trip = trip,
                momentsCount = timeline.moments.size,
                spending = timeline.spending,
            )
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
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                is TimelineItem.Moment -> MomentBubble(
                                    moment = item.moment,
                                    place = item.moment.placeId?.let { indexes.placesById[it] },
                                    isOrganization = isOrganization,
                                )

                                is TimelineItem.Bill -> BillBubble(bill = item.bill)
                            }
                        }
                    }
                }
            }
        }
    }
}
