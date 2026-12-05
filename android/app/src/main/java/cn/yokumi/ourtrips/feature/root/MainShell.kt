package cn.yokumi.ourtrips.feature.root

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navigation
import androidx.navigation.toRoute
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.deeplink.PendingInviteLink
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SessionState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.feature.calendar.CalendarFocusRequest
import cn.yokumi.ourtrips.feature.calendar.CalendarTabScreen
import cn.yokumi.ourtrips.feature.map.MapTabBindings
import cn.yokumi.ourtrips.feature.map.MapTabScreen
import cn.yokumi.ourtrips.feature.review.ReviewTabBindings
import cn.yokumi.ourtrips.feature.review.ReviewTabScreen
import cn.yokumi.ourtrips.feature.trips.TripDetailScreen
import cn.yokumi.ourtrips.feature.trips.TripsTabScreen

/** 四个 Tab 的清单；选中/未选中图标对齐 iOS MainTabView 的 SF Symbols（map / journey / calendar / sparkles）。 */
private data class MainTabSpec(
    val route: Any,
    val homeRoute: Any,
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

private val mainTabs = listOf(
    MainTabSpec(MapTabRoute, MapHomeRoute, R.string.tab_map, Icons.Outlined.Map, Icons.Filled.Map),
    MainTabSpec(TripsTabRoute, TripsHomeRoute, R.string.tab_trips, Icons.Outlined.Route, Icons.Filled.Route),
    MainTabSpec(
        CalendarTabRoute,
        CalendarHomeRoute,
        R.string.tab_calendar,
        Icons.Outlined.CalendarMonth,
        Icons.Filled.CalendarMonth,
    ),
    MainTabSpec(
        ReviewTabRoute,
        ReviewHomeRoute,
        R.string.tab_review,
        Icons.Outlined.AutoAwesome,
        Icons.Filled.AutoAwesome,
    ),
)

private val topLevelDestinations = listOf(
    MapHomeRoute::class,
    TripsHomeRoute::class,
    CalendarHomeRoute::class,
    ReviewHomeRoute::class,
)

/**
 * 登录后的主界面外壳：顶部空间切换菜单与用户菜单，底部四个 Tab，全局模态弹窗由 [ModalHost] 承载。
 * 全部状态与动作都由参数传入，便于预览和测试。
 * 内层的 [NavHost] 按 Tab 嵌套四个子导航图，各 Tab 维护独立返回栈；进入子页面时隐藏外层顶栏与底栏，
 * 由子页面自身的 Scaffold 接管完整窗口边距。空间切换时外层导航到新代序的 [MainRoute]，
 * 本组合整体重建，各 Tab 与子页面的状态随之清空。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MainShell(
    session: SessionState,
    space: ActiveSpaceState,
    onLogout: () -> Unit,
    onRetrySpace: () -> Unit,
    onSwitchSpace: (String) -> Unit,
    invite: PendingInviteLink?,
    invitePreview: InvitePreviewUiState,
    existingSpace: SpaceDTO?,
    onDismissInvite: () -> Unit,
    onAcceptInvite: () -> Unit,
    onEnterExistingSpace: (SpaceDTO) -> Unit,
    mapTab: MapTabBindings,
    modifier: Modifier = Modifier,
    reviewTabContent: @Composable (
        space: ActiveSpaceState,
        onOpenTrip: (String) -> Unit,
        onOpenCalendarDate: (String) -> Unit,
        onRefresh: () -> Unit,
    ) -> Unit = { currentSpace, openTrip, openCalendarDate, refresh ->
        ReviewTabScreen(
            space = currentSpace,
            bindings = ReviewTabBindings(),
            onOpenTrip = openTrip,
            onOpenCalendarDate = openCalendarDate,
            onRefresh = refresh,
        )
    },
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isTopLevel = currentDestination.isTopLevelDestination()
    // 快照不变时复用同一份查找表，供各 Tab 读取。
    val indexes = space.snapshot?.let { snapshot -> remember(snapshot) { SnapshotIndexes(snapshot) } }
    var calendarFocusRequest by remember { mutableStateOf<CalendarFocusRequest?>(null) }

    fun openCalendarDate(dateKey: String) {
        val nextRevision = (calendarFocusRequest?.revision ?: 0) + 1
        calendarFocusRequest = CalendarFocusRequest(revision = nextRevision, dateKey = dateKey)
        navController.navigateToTab(CalendarTabRoute)
        navController.popBackStack(CalendarHomeRoute, inclusive = false)
    }

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = if (isTopLevel) ScaffoldDefaults.contentWindowInsets else WindowInsets(0, 0, 0, 0),
            topBar = {
                if (isTopLevel) {
                    TopAppBar(
                        title = {
                            SpaceSwitcherMenu(
                                currentSlug = space.slug,
                                spaces = session.spaces,
                                onSwitchSpace = onSwitchSpace,
                            )
                        },
                        actions = {
                            session.user?.let { user ->
                                UserAvatarMenu(user = user, onLogout = onLogout)
                            }
                        },
                    )
                }
            },
            bottomBar = {
                if (isTopLevel) {
                    NavigationBar {
                        mainTabs.forEach { tab ->
                            val selected = currentDestination.inTab(tab.route)
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (selected) {
                                        navController.popBackStack(tab.homeRoute, inclusive = false)
                                    } else {
                                        navController.navigateToTab(tab.route)
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.icon,
                                        contentDescription = null,
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = MapTabRoute,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
            ) {
                navigation<MapTabRoute>(startDestination = MapHomeRoute) {
                    composable<MapHomeRoute> {
                        MapTabScreen(space = space, indexes = indexes, bindings = mapTab, onRetry = onRetrySpace)
                    }
                }
                navigation<TripsTabRoute>(startDestination = TripsHomeRoute) {
                    composable<TripsHomeRoute> {
                        TripsTabScreen(
                            space = space,
                            indexes = indexes,
                            onOpenTrip = { tripId -> navController.navigate(TripDetailRoute(tripId)) },
                            onRefresh = onRetrySpace,
                        )
                    }
                    composable<TripDetailRoute> { entry ->
                        val detail = entry.toRoute<TripDetailRoute>()
                        TripDetailScreen(
                            space = space,
                            indexes = indexes,
                            tripId = detail.tripId,
                            onBack = {
                                if (navController.currentDestination?.hasRoute<TripDetailRoute>() == true) {
                                    navController.popBackStack()
                                }
                            },
                        )
                    }
                }
                navigation<CalendarTabRoute>(startDestination = CalendarHomeRoute) {
                    composable<CalendarHomeRoute> {
                        CalendarTabScreen(
                            space = space,
                            indexes = indexes,
                            onOpenTrip = { tripId -> navController.navigate(CalendarTripDetailRoute(tripId)) },
                            onRefresh = onRetrySpace,
                            focusRequest = calendarFocusRequest,
                        )
                    }
                    composable<CalendarTripDetailRoute> { entry ->
                        val detail = entry.toRoute<CalendarTripDetailRoute>()
                        TripDetailScreen(
                            space = space,
                            indexes = indexes,
                            tripId = detail.tripId,
                            onBack = {
                                if (navController.currentDestination?.hasRoute<CalendarTripDetailRoute>() == true) {
                                    navController.popBackStack()
                                }
                            },
                        )
                    }
                }
                navigation<ReviewTabRoute>(startDestination = ReviewHomeRoute) {
                    composable<ReviewHomeRoute> {
                        reviewTabContent(
                            space,
                            { tripId -> navController.navigate(ReviewTripDetailRoute(tripId)) },
                            ::openCalendarDate,
                            onRetrySpace,
                        )
                    }
                    composable<ReviewTripDetailRoute> { entry ->
                        val detail = entry.toRoute<ReviewTripDetailRoute>()
                        TripDetailScreen(
                            space = space,
                            indexes = indexes,
                            tripId = detail.tripId,
                            onBack = {
                                if (navController.currentDestination?.hasRoute<ReviewTripDetailRoute>() == true) {
                                    navController.popBackStack()
                                }
                            },
                        )
                    }
                }
            }
        }

        ModalHost(
            invite = invite,
            invitePreview = invitePreview,
            existingSpace = existingSpace,
            onDismissInvite = onDismissInvite,
            onAcceptInvite = onAcceptInvite,
            onEnterExistingSpace = onEnterExistingSpace,
        )
    }
}

/** 切换 Tab：按嵌套图保存并恢复各自的返回栈与局部状态，避免堆积重复条目。 */
private fun NavHostController.navigateToTab(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** 当前目的地是否属于某个 Tab 嵌套图（含其内部推入的子页面）。 */
private fun NavDestination?.inTab(route: Any): Boolean = this?.hierarchy?.any { it.hasRoute(route::class) } == true

/** 当前是否处于四个顶层 Tab 首页；首帧目的地尚未就绪时视为顶层，避免顶/底栏闪烁。 */
private fun NavDestination?.isTopLevelDestination(): Boolean = this == null || topLevelDestinations.any { hasRoute(it) }
