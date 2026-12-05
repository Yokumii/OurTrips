package cn.yokumi.ourtrips.feature.review

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.model.CostInfo
import cn.yokumi.ourtrips.core.model.CostKind
import cn.yokumi.ourtrips.core.model.CostVerdict
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.SpaceMemberDTO
import cn.yokumi.ourtrips.core.model.SpaceRole
import cn.yokumi.ourtrips.core.model.SpaceType
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.feature.root.PreviewSamples
import cn.yokumi.ourtrips.feature.root.SpaceTabShell

/**
 * 年度与生涯回顾 Tab（对齐 iOS `ReviewTabView` 与 `DESIGN.md`）：
 * 支持「人生 / 单年」切换、巨型照片镂空标题、多币种统计网格、「每一年」表格、
 * 单年 365 天日历墙、多布局高光时刻、可交互足迹版图、旅程轨迹卡片、双边框衬线体餐厅菜单与组织同行贡献。
 */
@Composable
internal fun ReviewTabScreen(
    space: ActiveSpaceState,
    indexes: SnapshotIndexes?,
    bindings: ReviewTabBindings = ReviewTabBindings(),
    onOpenTrip: (String) -> Unit = {},
    onOpenCalendarDate: (String) -> Unit = {},
    onOpenPhoto: ((List<MediaDTO>, Int) -> Unit)? = null,
    onRefresh: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val snapshot = space.snapshot
    if (snapshot == null || indexes == null) {
        SpaceTabShell(
            space = space,
            icon = Icons.Outlined.AutoAwesome,
            title = stringResource(R.string.tab_review),
            summary = null,
            onRetry = onRefresh,
            modifier = modifier,
        )
        return
    }

    val state = bindings.reviewState ?: remember(snapshot, indexes, bindings.cities, bindings.selectedYear) {
        ReviewModel.compute(
            snapshot = snapshot,
            indexes = indexes,
            cities = bindings.cities,
            requestedYear = bindings.selectedYear,
        )
    }

    var highlightedCityId by rememberSaveable { mutableStateOf<String?>(null) }
    var fitFootprintToVisited by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(state.selectedYear) {
        highlightedCityId = null
    }

    PullToRefreshBox(
        isRefreshing = space.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(26.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("review.list"),
        ) {
            item(key = "year-bar") {
                ReviewYearFilterBar(
                    years = state.availableYears,
                    selectedYear = state.selectedYear,
                    onSelectYear = { year ->
                        highlightedCityId = null
                        bindings.onSetYear(year)
                    },
                )
            }

            item(key = "hero") {
                ReviewHeroSection(state = state)
            }

            if (state.isEmpty) {
                item(key = "empty") {
                    ReviewEmptyStateCard()
                }
            } else {
                if (state.isLife) {
                    if (state.lifeYearRows.isNotEmpty()) {
                        item(key = "life-years") {
                            ReviewLifeYearsSection(
                                rows = state.lifeYearRows,
                                onSelectYear = { year ->
                                    highlightedCityId = null
                                    bindings.onSetYear(year)
                                },
                            )
                        }
                    }
                } else {
                    state.yearMosaic?.let { mosaic ->
                        item(key = "year-mosaic-${mosaic.year}") {
                            ReviewYearMosaicSection(
                                mosaic = mosaic,
                                onOpenCalendarDate = onOpenCalendarDate,
                            )
                        }
                    }
                    if (state.highlightItems.isNotEmpty()) {
                        item(key = "highlights") {
                            ReviewHighlightsSection(
                                items = state.highlightItems,
                                onOpenCalendarDate = onOpenCalendarDate,
                            )
                        }
                    }
                }

                item(key = "footprint") {
                    ReviewFootprintSection(
                        state = state,
                        cities = bindings.cities,
                        highlightedCityId = highlightedCityId,
                        fitToVisited = fitFootprintToVisited,
                        onToggleFitMode = { fitFootprintToVisited = !fitFootprintToVisited },
                        onSelectCity = { tapped -> highlightedCityId = tapped },
                    )
                }

                if (state.tripCards.isNotEmpty()) {
                    item(key = "trip-cards") {
                        ReviewTripCardsSection(
                            tripCards = state.tripCards,
                            totalTripDays = state.totalTripDays,
                            availableYears = state.availableYears,
                            onOpenTrip = onOpenTrip,
                        )
                    }
                }

                if (state.foodMenu.courses.isNotEmpty()) {
                    item(key = "food-menu") {
                        ReviewFoodMenuSection(
                            menu = state.foodMenu,
                            isLife = state.isLife,
                            onOpenCalendarDate = onOpenCalendarDate,
                            onOpenPhoto = onOpenPhoto,
                        )
                    }
                }

                if (state.isOrganization && state.memberContributions.isNotEmpty()) {
                    item(key = "contributions") {
                        ReviewContributionsSection(rows = state.memberContributions)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewYearFilterBar(years: List<Int>, selectedYear: Int?, onSelectYear: (Int?) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
    ) {
        ReviewYearPill(
            label = stringResource(R.string.review_year_life),
            selected = selectedYear == null,
            isNumeric = false,
            onClick = { onSelectYear(null) },
            modifier = Modifier.testTag("review.year.life"),
        )
        for (year in years) {
            ReviewYearPill(
                label = year.toString(),
                selected = selectedYear == year,
                isNumeric = true,
                onClick = { onSelectYear(year) },
                modifier = Modifier.testTag("review.year.$year"),
            )
        }
    }
}

@Composable
private fun ReviewYearPill(
    label: String,
    selected: Boolean,
    isNumeric: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
    val contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    val border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)

    Surface(
        shape = CircleShape,
        color = containerColor,
        border = border,
        modifier = modifier
            .height(34.dp)
            .clip(CircleShape)
            .semantics { this.selected = selected }
            .clickable(role = Role.Tab, onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 14.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    fontFamily = if (isNumeric) FontFamily.Monospace else FontFamily.Default,
                    fontFeatureSettings = if (isNumeric) "tnum" else null,
                ),
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ReviewEmptyStateCard(modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("review.empty"),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(30.dp),
            )
            Text(
                text = stringResource(R.string.review_empty_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.review_empty_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun reviewPreviewSnapshot() =
    PreviewSamples.snapshot(placeCount = 2, tripCount = 2, momentCount = 0).let { base ->
        val orgSpace = base.space.copy(name = "好友旅行团", type = SpaceType.ORGANIZATION, memberCount = 2)
        val members = listOf(
            SpaceMemberDTO(
                userId = "usr_demo",
                name = "示例用户",
                email = "demo@example.com",
                avatarColor = "#3b82f6",
                role = SpaceRole.OWNER,
                joinedAt = "2026-01-01T00:00:00.000Z",
            ),
            SpaceMemberDTO(
                userId = "usr_2",
                name = "同行伙伴",
                email = "friend@example.com",
                avatarColor = "#10b981",
                role = SpaceRole.MEMBER,
                joinedAt = "2026-01-01T00:00:00.000Z",
            ),
        )
        val places = base.places.mapIndexed { idx, p ->
            p.copy(city = if (idx == 0) "杭州市" else "苏州市", name = if (idx == 0) "西湖楼外楼" else "平江路")
        }
        base.copy(
            space = orgSpace,
            members = members,
            places = places,
            moments = listOf(
                MomentDTO(
                    id = "mom_1",
                    spaceId = orgSpace.id,
                    tripId = "trp_0",
                    placeId = "plc_0",
                    authorId = "usr_demo",
                    authorName = "示例用户",
                    authorAvatarColor = "#3b82f6",
                    kind = MomentKind.MOMENT,
                    occurredAt = "2026-01-02T12:00:00.000Z",
                    dateKey = "2026-01-02",
                    text = "西湖边的第一顿东坡肉，入口即化。",
                    cost = CostInfo(
                        kind = CostKind.FOOD,
                        items = listOf("东坡肉", "龙井虾仁"),
                        verdict = CostVerdict.GOOD,
                        amount = 228.0,
                        currency = "CNY",
                        people = 2,
                    ),
                    media = emptyList(),
                    createdAt = "2026-01-02T12:00:00.000Z",
                    updatedAt = "2026-01-02T12:00:00.000Z",
                ),
                MomentDTO(
                    id = "mom_2",
                    spaceId = orgSpace.id,
                    tripId = "trp_0",
                    placeId = "plc_1",
                    authorId = "usr_2",
                    authorName = "同行伙伴",
                    authorAvatarColor = "#10b981",
                    kind = MomentKind.MOMENT,
                    occurredAt = "2026-01-03T18:30:00.000Z",
                    dateKey = "2026-01-03",
                    text = "网红甜品排队太久，味道一般。",
                    cost = CostInfo(
                        kind = CostKind.FOOD,
                        items = listOf("桂花糕"),
                        verdict = CostVerdict.BAD,
                        amount = 64.0,
                        currency = "CNY",
                        people = 2,
                    ),
                    media = emptyList(),
                    createdAt = "2026-01-03T18:30:00.000Z",
                    updatedAt = "2026-01-03T18:30:00.000Z",
                ),
            ),
        )
    }

@Preview(showBackground = true)
@Composable
private fun ReviewTabScreenLightPreview() {
    OurTripsTheme {
        val snapshot = reviewPreviewSnapshot()
        ReviewTabScreen(
            space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
            indexes = SnapshotIndexes(snapshot),
            bindings = ReviewTabBindings(selectedYear = 2026),
        )
    }
}

@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ReviewTabScreenDarkPreview() {
    OurTripsTheme {
        val snapshot = reviewPreviewSnapshot()
        ReviewTabScreen(
            space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
            indexes = SnapshotIndexes(snapshot),
            bindings = ReviewTabBindings(selectedYear = null),
        )
    }
}
