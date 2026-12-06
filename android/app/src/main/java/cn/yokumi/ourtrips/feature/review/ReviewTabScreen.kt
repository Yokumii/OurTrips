package cn.yokumi.ourtrips.feature.review

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.EditorialPullToRefreshBox
import cn.yokumi.ourtrips.core.designsystem.EditorialYearFilterBar
import cn.yokumi.ourtrips.core.designsystem.LocalFloatingChromeInsets
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.media.ShareImageHelper
import cn.yokumi.ourtrips.core.media.rememberAuthenticatedMediaLoader
import cn.yokumi.ourtrips.core.media.rememberAvatarMediaLoader
import cn.yokumi.ourtrips.core.model.CostInfo
import cn.yokumi.ourtrips.core.model.CostKind
import cn.yokumi.ourtrips.core.model.CostVerdict
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.SpaceMemberDTO
import cn.yokumi.ourtrips.core.model.SpaceRole
import cn.yokumi.ourtrips.core.model.SpaceType
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.feature.root.PreviewSamples
import cn.yokumi.ourtrips.feature.root.SpaceTabShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 年度与生涯回顾 Tab（对齐 iOS `ReviewTabView` 与 `DESIGN.md`）：
 * 支持「人生 / 单年」切换、巨型照片镂空标题、多币种统计网格、「每一年」表格、
 * 单年 365 天日历墙、多布局高光时刻、可交互足迹版图、旅程轨迹卡片、双边框衬线体餐厅菜单与组织同行贡献。
 */
@Composable
internal fun ReviewTabScreen(
    space: ActiveSpaceState,
    bindings: ReviewTabBindings = ReviewTabBindings(),
    onOpenTrip: (String) -> Unit = {},
    onOpenCalendarDate: (String) -> Unit = {},
    onRefresh: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val snapshot = space.snapshot
    if (snapshot == null) {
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

    val state = bindings.reviewState
    if (state == null) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .testTag("review.computing"),
        ) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
        }
        return
    }

    var highlightedCityId by rememberSaveable(state.selectedYear) { mutableStateOf<String?>(null) }
    var fitFootprintToVisited by rememberSaveable { mutableStateOf(true) }
    var isExporting by remember { mutableStateOf(false) }
    val shellBottom = LocalFloatingChromeInsets.current.calculateBottomPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val isInspection = LocalInspectionMode.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val mediaLoader = if (isInspection) null else rememberAuthenticatedMediaLoader()
    val avatarLoader = if (isInspection) null else rememberAvatarMediaLoader()

    fun exportLongImage() {
        if (isExporting || state.isEmpty || mediaLoader == null || avatarLoader == null) return
        isExporting = true
        scope.launch {
            try {
                val assets = preloadReviewExportAssets(
                    state = state,
                    mediaLoader = mediaLoader,
                    avatarLoader = avatarLoader,
                    density = density,
                )
                val labels = ReviewLongImageLabels.fromResources(resources)
                val bitmap = withContext(Dispatchers.Default) {
                    ReviewLongImageRenderer.render(
                        state = state,
                        cities = bindings.cities,
                        assets = assets,
                        labels = labels,
                    )
                }
                if (bitmap == null) {
                    bindings.onShowMessage(resources.getString(R.string.review_export_failed))
                    return@launch
                }
                val shared = ShareImageHelper.shareBitmap(
                    context = context,
                    bitmap = bitmap,
                    fileNamePrefix = reviewExportFileTag(snapshot.space.slug, state.selectedYear),
                    chooserTitle = resources.getString(R.string.review_export_share_title),
                )
                if (!shared) {
                    bindings.onShowMessage(resources.getString(R.string.review_export_failed))
                }
            } finally {
                isExporting = false
            }
        }
    }

    EditorialPullToRefreshBox(
        isRefreshing = space.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = 28.dp + shellBottom + navBottom,
            ),
            verticalArrangement = Arrangement.spacedBy(26.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("review.list"),
        ) {
            item(key = "year-bar") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ReviewYearFilterBar(
                        years = state.availableYears,
                        selectedYear = state.selectedYear,
                        onSelectYear = bindings.onSetYear,
                        modifier = Modifier.weight(1f),
                    )
                    ReviewExportPillButton(
                        isExporting = isExporting,
                        enabled = !isExporting && !state.isEmpty,
                        onClick = ::exportLongImage,
                    )
                }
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
                                onSelectYear = bindings.onSetYear,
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
private fun ReviewYearFilterBar(
    years: List<Int>,
    selectedYear: Int?,
    onSelectYear: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    EditorialYearFilterBar(
        years = years,
        selectedYear = selectedYear,
        allLabel = stringResource(R.string.review_year_life),
        showYearDots = false,
        allowToggleOff = false,
        floating = false,
        allTestTag = "review.year.life",
        yearTestTagPrefix = "review.year.",
        onSelectYear = onSelectYear,
        modifier = modifier,
    )
}

@Composable
private fun ReviewExportPillButton(
    isExporting: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        tonalElevation = 0.dp,
        modifier = modifier.testTag("review.exportButton"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        ) {
            if (isExporting) {
                CircularProgressIndicator(
                    strokeWidth = 1.8.dp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(13.dp),
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = null,
                    tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = if (isExporting) {
                    stringResource(R.string.review_export_generating)
                } else {
                    stringResource(R.string.review_export_button)
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.tertiary,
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
            bindings = ReviewTabBindings(
                reviewState = ReviewModel.compute(
                    snapshot = snapshot,
                    indexes = SnapshotIndexes(snapshot),
                    cities = emptyList(),
                    requestedYear = 2026,
                ),
            ),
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
            bindings = ReviewTabBindings(
                reviewState = ReviewModel.compute(
                    snapshot = snapshot,
                    indexes = SnapshotIndexes(snapshot),
                    cities = emptyList(),
                    requestedYear = null,
                ),
            ),
        )
    }
}
