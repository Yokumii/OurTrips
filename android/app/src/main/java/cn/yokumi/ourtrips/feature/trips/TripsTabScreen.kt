package cn.yokumi.ourtrips.feature.trips

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaImage
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.feature.map.tripColor
import cn.yokumi.ourtrips.feature.root.SpaceTabShell

/**
 * 旅程 Tab：年份分组卡片列表（封面缩略图 + 里程摘要）、搜索与年份过滤、下拉刷新，
 * 点击卡片进入 [TripDetailScreen]。编辑器与回放入口随对应功能迁移。
 */
@Composable
internal fun TripsTabScreen(
    space: ActiveSpaceState,
    indexes: SnapshotIndexes?,
    onOpenTrip: (String) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snapshot = space.snapshot
    if (snapshot == null || indexes == null) {
        SpaceTabShell(
            space = space,
            icon = Icons.Outlined.Route,
            title = stringResource(R.string.tab_trips),
            summary = null,
            onRetry = onRefresh,
            modifier = modifier,
        )
        return
    }

    var query by rememberSaveable { mutableStateOf("") }
    var selectedYear by rememberSaveable { mutableStateOf<Int?>(null) }

    val filtered = remember(snapshot.trips, selectedYear, query) {
        TripsFilter.filter(snapshot.trips, selectedYear, query)
    }
    val groups = remember(filtered) { TripsFilter.groupByYear(filtered) }
    val allYears = indexes.availableYears

    PullToRefreshBox(
        isRefreshing = space.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
        if (snapshot.trips.isEmpty()) {
            EmptyTripsState()
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "summary") {
                    TripsSummaryHeader(
                        count = filtered.size,
                        totalDays = filtered.sumOf { it.dayCount },
                        totalKm = filtered.sumOf { it.totalKm }.toInt(),
                        years = allYears,
                        selectedYear = selectedYear,
                        onYearChange = { selectedYear = it },
                        query = query,
                        onQueryChange = { query = it },
                    )
                }

                if (filtered.isEmpty()) {
                    item(key = "no-match") {
                        Text(
                            text = stringResource(R.string.trips_search_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 32.dp),
                        )
                    }
                } else {
                    for ((year, tripsInYear) in groups) {
                        item(key = "year-$year") {
                            Text(
                                text = year,
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                            )
                        }
                        for (trip in tripsInYear) {
                            item(key = trip.id) {
                                TripRowCard(
                                    trip = trip,
                                    cover = coverMediaFor(trip, indexes),
                                    allYears = allYears,
                                    onClick = { onOpenTrip(trip.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 封面：旅程时刻列表里的第一张媒体缩略图（严格按快照的 momentIds）。 */
private fun coverMediaFor(trip: TripDTO, indexes: SnapshotIndexes): MediaDTO? =
    trip.momentIds.firstNotNullOfOrNull { momentId -> indexes.momentsById[momentId]?.media?.firstOrNull() }

@Composable
private fun TripsSummaryHeader(
    count: Int,
    totalDays: Int,
    totalKm: Int,
    years: List<Int>,
    selectedYear: Int?,
    onYearChange: (Int?) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = if (totalKm > 0) {
                stringResource(R.string.trips_summary_km, count, totalDays, totalKm)
            } else {
                stringResource(R.string.trips_summary, count, totalDays)
            },
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text(stringResource(R.string.trips_search_hint)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.fillMaxWidth(),
        )

        if (years.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                YearChip(
                    label = stringResource(R.string.map_year_all),
                    selected = selectedYear == null,
                    onClick = { onYearChange(null) },
                )
                for (year in years) {
                    YearChip(
                        label = year.toString(),
                        selected = selectedYear == year,
                        onClick = { onYearChange(if (selectedYear == year) null else year) },
                    )
                }
            }
        }
    }
}

@Composable
private fun YearChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    )
}

@Composable
private fun TripRowCard(
    trip: TripDTO,
    cover: MediaDTO?,
    allYears: List<Int>,
    onClick: () -> Unit,
) {
    val accent = tripColor(trip, allYears)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(12.dp),
        ) {
            Box(modifier = Modifier.size(66.dp)) {
                if (cover != null) {
                    AuthenticatedMediaImage(
                        path = cover.thumbUrl,
                        mimeTypeHint = cover.mimeType,
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp)),
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp)),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Route,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                        .size(10.dp)
                        .background(accent, CircleShape),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.weight(1f)) {
                Text(
                    text = trip.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (trip.description.isNotEmpty()) {
                    Text(
                        text = trip.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = metaLine(trip),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.width(4.dp))
        }
    }
}

/** 「日期 · N 天 · N 站 · K km」，结构与 iOS 一致。 */
@Composable
private fun metaLine(trip: TripDTO): String {
    val parts = buildList {
        add(DateText.formatDateRange(trip.startDate, trip.endDate))
        add(stringResource(R.string.trips_meta_days, trip.dayCount))
        if (trip.placeIds.isNotEmpty()) {
            add(stringResource(R.string.trips_meta_stops, trip.placeIds.size))
        }
        if (trip.totalKm > 0) {
            add(stringResource(R.string.trips_meta_km, trip.totalKm.toInt()))
        }
    }
    return parts.joinToString(" · ")
}

@Composable
private fun EmptyTripsState(modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Route,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(42.dp),
            )
            Text(
                text = stringResource(R.string.trips_empty_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.trips_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
