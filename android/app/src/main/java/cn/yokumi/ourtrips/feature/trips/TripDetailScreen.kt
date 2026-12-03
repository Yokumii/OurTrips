package cn.yokumi.ourtrips.feature.trips

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.parseHexColor
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaImage
import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.BillKind
import cn.yokumi.ourtrips.core.model.CostInfo
import cn.yokumi.ourtrips.core.model.CostKind
import cn.yokumi.ourtrips.core.model.CostVerdict
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.SpaceType
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.spending.SpendingMath
import cn.yokumi.ourtrips.core.spending.SpendingTotal
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.core.text.CurrencyText
import cn.yokumi.ourtrips.core.text.DateText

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
    val resolvedIndexes = indexes
    val trip = resolvedIndexes?.tripsById?.get(tripId)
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
        if (resolvedIndexes == null || trip == null) {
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
            tripId = tripId,
            space = space,
            indexes = resolvedIndexes,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        )
    }
}

@Composable
private fun TripDetailContent(
    tripId: String,
    space: ActiveSpaceState,
    indexes: SnapshotIndexes,
    modifier: Modifier = Modifier,
) {
    val trip = indexes.tripsById[tripId] ?: return
    val isOrganization = space.snapshot?.space?.type == SpaceType.ORGANIZATION
    val tripMoments = trip.momentIds.mapNotNull { indexes.momentsById[it] }.sortedBy { it.occurredAt }
    val tripBills = space.snapshot?.bills.orEmpty().filter { bill ->
        bill.tripId == trip.id ||
            (bill.tripId == null && bill.dateKey >= trip.startDate && bill.dateKey <= trip.endDate)
    }.sortedBy { it.occurredAt }
    val collage = tripMoments.flatMap { it.media }.take(6)
    val spending = remember(tripMoments, tripBills) { SpendingMath.aggregateSpending(tripMoments, tripBills) }
    val stopIndexByMomentId = tripMoments.mapIndexed { index, moment -> moment.id to index }.toMap()
    val days = remember(tripMoments, tripBills) { groupDays(tripMoments, tripBills) }

    LazyColumn(
        modifier = modifier,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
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

        if (collage.isNotEmpty()) {
            item(key = "collage") {
                MediaGrid(media = collage)
            }
        }

        item(key = "metrics") {
            MetricsGrid(
                trip = trip,
                momentsCount = tripMoments.size,
                spending = spending,
            )
        }

        if (days.isEmpty()) {
            item(key = "timeline-empty") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Person,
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
            for (day in days) {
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

// ---- 时间线数据 ----

private sealed interface TimelineItem {
    val dateKey: String
    val occurredAt: String

    data class Moment(val moment: MomentDTO) : TimelineItem {
        override val dateKey: String get() = moment.dateKey
        override val occurredAt: String get() = moment.occurredAt
    }

    data class Bill(val bill: BillDTO) : TimelineItem {
        override val dateKey: String get() = bill.dateKey
        override val occurredAt: String get() = bill.occurredAt
    }
}

private data class TimelineDay(val dateKey: String, val items: List<TimelineItem>)

private fun groupDays(moments: List<MomentDTO>, bills: List<BillDTO>): List<TimelineDay> {
    val byDay = LinkedHashMap<String, MutableList<TimelineItem>>()
    for (moment in moments) {
        byDay.getOrPut(moment.dateKey) { mutableListOf() }.add(TimelineItem.Moment(moment))
    }
    for (bill in bills) {
        byDay.getOrPut(bill.dateKey) { mutableListOf() }.add(TimelineItem.Bill(bill))
    }
    return byDay
        .map { (dateKey, items) -> TimelineDay(dateKey, items.sortedBy { it.occurredAt }) }
        .sortedBy { it.dateKey }
}

// ---- 组件 ----

@Composable
private fun DayCapsule(dateKey: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.weight(1f))
        Text(
            text = stringResource(
                R.string.trips_detail_day,
                DateText.formatDate(dateKey),
                DateText.weekday(dateKey),
            ),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .background(
                    MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(50),
                )
                .padding(horizontal = 12.dp, vertical = 5.dp),
        )
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun MomentBubble(
    moment: MomentDTO,
    place: PlaceDTO?,
    isOrganization: Boolean,
) {
    val context = LocalContext.current
    Row(modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.width(30.dp))
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomEnd = 5.dp,
                bottomStart = 18.dp,
            ),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isOrganization) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(top = 10.dp),
                    ) {
                        AuthorDot(name = moment.authorName, hexColor = moment.authorAvatarColor)
                        Text(
                            text = moment.authorName,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = DateText.formatTimeHm(moment.occurredAt),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (moment.media.isNotEmpty()) {
                    MediaGrid(
                        media = moment.media,
                        modifier = Modifier.padding(horizontal = if (isOrganization) 8.dp else 0.dp),
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 10.dp),
                ) {
                    if (moment.kind == MomentKind.CHECKIN && moment.text.isEmpty() && place != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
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
                        Text(text = moment.text, style = MaterialTheme.typography.bodyMedium)
                    }

                    moment.cost?.let { cost ->
                        CostChips(cost = cost, context = context)
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        place?.let {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(
                                    imageVector = Icons.Filled.Place,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = it.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                        if (!isOrganization) {
                            Text(
                                text = DateText.formatTimeHm(moment.occurredAt),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthorDot(name: String, hexColor: String) {
    val background = parseHexColor(raw = hexColor, fallback = MaterialTheme.colorScheme.primary)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(18.dp)
            .background(background, CircleShape),
    ) {
        Text(
            text = name.trim().take(1).uppercase().ifEmpty { "?" },
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
        )
    }
}

@Composable
private fun CostChips(cost: CostInfo, context: Context) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        cost.verdict?.let { verdict ->
            val color = when (verdict) {
                CostVerdict.GOOD -> MaterialTheme.colorScheme.tertiary
                CostVerdict.OK -> Color(0xFFD97706)
                CostVerdict.BAD -> MaterialTheme.colorScheme.error
            }
            val label = when (cost.kind to verdict) {
                CostKind.FOOD to CostVerdict.GOOD -> R.string.verdict_food_good
                CostKind.FOOD to CostVerdict.OK -> R.string.verdict_food_ok
                CostKind.FOOD to CostVerdict.BAD -> R.string.verdict_food_bad
                CostKind.GENERAL to CostVerdict.GOOD -> R.string.verdict_general_good
                CostKind.GENERAL to CostVerdict.OK -> R.string.verdict_general_ok
                else -> R.string.verdict_general_bad
            }
            Text(
                text = context.getString(label),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = color,
                modifier = Modifier
                    .background(color.copy(alpha = 0.15f), RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }

        if (cost.items.isNotEmpty()) {
            Text(
                text = cost.items.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }

        cost.amount?.takeIf { it > 0 }?.let { amount ->
            Text(
                text = CurrencyText.formatCurrency(amount, cost.currency),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun BillBubble(bill: BillDTO) {
    val context = LocalContext.current
    val amountText = if (bill.kind == BillKind.REFUND) {
        stringResource(R.string.trips_detail_refund, CurrencyText.formatCurrency(bill.amount, bill.currency))
    } else {
        CurrencyText.formatCurrency(bill.amount, bill.currency)
    }
    Row(modifier = Modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomEnd = 16.dp,
                bottomStart = 5.dp,
            ),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.weight(1f),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = amountText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (bill.kind == BillKind.REFUND) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = DateText.formatTimeHm(bill.occurredAt),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (bill.note.isNotEmpty()) {
                    Text(
                        text = bill.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = bill.authorName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(30.dp))
    }
}

/** 照片网格：1 张 4:3，2 张双列，3 张及以上 58/42 拼图并叠加 +N（对齐 iOS MomentPhotoGrid）。 */
@Composable
private fun MediaGrid(
    media: List<MediaDTO>,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    when {
        media.size == 1 -> {
            AuthenticatedMediaImage(
                path = media[0].thumbUrl,
                mimeTypeHint = media[0].mimeType,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .background(MaterialTheme.colorScheme.surfaceVariant, shape),
            )
        }

        media.size == 2 -> {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = modifier.fillMaxWidth(),
            ) {
                for (item in media.take(2)) {
                    AuthenticatedMediaImage(
                        path = item.thumbUrl,
                        mimeTypeHint = item.mimeType,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(3f / 4f),
                    )
                }
            }
        }

        else -> {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 2f),
            ) {
                AuthenticatedMediaImage(
                    path = media[0].thumbUrl,
                    mimeTypeHint = media[0].mimeType,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxSize(),
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxSize(),
                ) {
                    AuthenticatedMediaImage(
                        path = media[1].thumbUrl,
                        mimeTypeHint = media[1].mimeType,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                    Box(modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                    ) {
                        AuthenticatedMediaImage(
                            path = media[2].thumbUrl,
                            mimeTypeHint = media[2].mimeType,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (media.size > 3) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.45f)),
                            ) {
                                Text(
                                    text = "+${media.size - 3}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 指标条：天数(+地点)、时刻(+照片)、里程(+驾车)、花销（按需出现）。 */
@Composable
private fun MetricsGrid(
    trip: TripDTO,
    momentsCount: Int,
    spending: List<SpendingTotal>,
) {
    val items = buildList {
        add(Triple(trip.dayCount.toString(), stringResource(R.string.trips_unit_days), stringResource(R.string.trips_metric_places, trip.placeIds.size)))
        add(Triple(momentsCount.toString(), stringResource(R.string.trips_unit_moments), stringResource(R.string.trips_metric_photos, trip.photoCount)))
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
