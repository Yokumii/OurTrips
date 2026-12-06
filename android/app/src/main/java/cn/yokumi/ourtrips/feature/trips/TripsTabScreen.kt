package cn.yokumi.ourtrips.feature.trips

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.EditorialPullToRefreshBox
import cn.yokumi.ourtrips.core.designsystem.EditorialSearchField
import cn.yokumi.ourtrips.core.designsystem.EditorialYearFilterBar
import cn.yokumi.ourtrips.core.designsystem.LocalFloatingChromeInsets
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaImage
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.core.ui.tripColor
import cn.yokumi.ourtrips.feature.root.SpaceTabShell

/**
 * 旅程 Tab（对齐 iOS `TripsTabView` 与 DESIGN.md 暖纸编辑风）：
 * 年份分组卡片列表（封面缩略图 + 白边色点 + 里程摘要 + 右箭头）、紧凑搜索框、统一胶囊年份条与下拉刷新。
 */
@Composable
internal fun TripsTabScreen(
    space: ActiveSpaceState,
    indexes: SnapshotIndexes?,
    onOpenTrip: (String) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    onCreateTrip: (() -> Unit)? = null,
    isSyncingRoutes: Boolean = false,
    onSyncRoutes: (() -> Unit)? = null,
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
    val shellBottom = LocalFloatingChromeInsets.current.calculateBottomPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    EditorialPullToRefreshBox(
        isRefreshing = space.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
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
                    bottom = 24.dp + shellBottom + navBottom,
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
                        onCreateTrip = onCreateTrip,
                        isSyncingRoutes = isSyncingRoutes,
                        onSyncRoutes = onSyncRoutes,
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
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = MaterialTheme.colorScheme.tertiary,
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
    onCreateTrip: (() -> Unit)?,
    isSyncingRoutes: Boolean,
    onSyncRoutes: (() -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = if (totalKm > 0) {
                    stringResource(R.string.trips_summary_km, count, totalDays, totalKm)
                } else {
                    stringResource(R.string.trips_summary, count, totalDays)
                },
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onSyncRoutes != null) {
                Surface(
                    onClick = onSyncRoutes,
                    enabled = !isSyncingRoutes,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        if (isSyncingRoutes) {
                            CircularProgressIndicator(strokeWidth = 1.8.dp, modifier = Modifier.size(13.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Sync,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Text(
                            text = stringResource(R.string.trips_sync_routes),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            if (onCreateTrip != null) {
                Surface(
                    onClick = onCreateTrip,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(R.string.trips_new_button),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
            }
        }

        EditorialSearchField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = stringResource(R.string.trips_search_hint),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )

        if (years.isNotEmpty()) {
            EditorialYearFilterBar(
                years = years,
                selectedYear = selectedYear,
                allLabel = stringResource(R.string.map_year_all),
                showYearDots = false,
                allowToggleOff = true,
                floating = false,
                onSelectYear = onYearChange,
            )
        }
    }
}

@Composable
private fun TripRowCard(trip: TripDTO, cover: MediaDTO?, allYears: List<Int>, onClick: () -> Unit) {
    val accent = tripColor(trip, allYears)
    val cardShape = RoundedCornerShape(18.dp)
    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(66.dp)
                    .clip(RoundedCornerShape(14.dp)),
            ) {
                if (cover != null) {
                    AuthenticatedMediaImage(
                        path = cover.thumbUrl,
                        mimeTypeHint = cover.mimeType,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceVariant),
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
                        .background(accent, CircleShape)
                        .border(1.5.dp, Color.White, CircleShape),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.weight(1f)) {
                Text(
                    text = trip.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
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
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.tertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(18.dp),
            )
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
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(42.dp),
            )
            Text(
                text = stringResource(R.string.trips_empty_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.trips_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
