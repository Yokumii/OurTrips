package cn.yokumi.ourtrips.feature.root

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.feature.calendar.CalendarTabScreen
import cn.yokumi.ourtrips.feature.map.MapTabScreen
import cn.yokumi.ourtrips.feature.review.ReviewTabScreen
import cn.yokumi.ourtrips.feature.trips.TripsTabScreen
import androidx.compose.runtime.remember

/** 四个 Tab 的清单；选中/未选中图标对齐 iOS MainTabView 的 SF Symbols（map / journey / calendar / sparkles）。 */
private data class MainTabSpec(
    val route: Any,
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

private val mainTabs = listOf(
    MainTabSpec(MapTabRoute, R.string.tab_map, Icons.Outlined.Map, Icons.Filled.Map),
    MainTabSpec(TripsTabRoute, R.string.tab_trips, Icons.Outlined.Route, Icons.Filled.Route),
    MainTabSpec(CalendarTabRoute, R.string.tab_calendar, Icons.Outlined.CalendarMonth, Icons.Filled.CalendarMonth),
    MainTabSpec(ReviewTabRoute, R.string.tab_review, Icons.Outlined.AutoAwesome, Icons.Filled.AutoAwesome),
)

/**
 * 登录后的主界面外壳：顶部当前空间与退出登录，底部四个 Tab。
 * 内层的 [NavHost] 为每个 Tab 维护独立的返回栈；空间切换时外层导航到新代序的 [MainRoute]，
 * 本组合整体重建，各 Tab 的局部状态随之清空。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MainShell(
    space: ActiveSpaceState,
    onLogout: () -> Unit,
    onRetrySpace: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    // 快照不变时复用同一份查找表，供各 Tab 读取。
    val indexes = space.snapshot?.let { snapshot -> remember(snapshot) { SnapshotIndexes(snapshot) } }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    val spaceName = space.snapshot?.space?.name
                        ?: space.slug
                        ?: stringResource(R.string.main_loading_space)
                    Text(spaceName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                actions = {
                    IconButton(onClick = onLogout) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Logout,
                            contentDescription = stringResource(R.string.main_sign_out),
                        )
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                mainTabs.forEach { tab ->
                    val selected = currentDestination.inTab(tab.route)
                    NavigationBarItem(
                        selected = selected,
                        onClick = { navController.navigateToTab(tab.route) },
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
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = MapTabRoute,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            composable<MapTabRoute> {
                MapTabScreen(space = space, indexes = indexes, onRetry = onRetrySpace)
            }
            composable<TripsTabRoute> {
                TripsTabScreen(space = space, indexes = indexes, onRetry = onRetrySpace)
            }
            composable<CalendarTabRoute> {
                CalendarTabScreen(space = space, indexes = indexes, onRetry = onRetrySpace)
            }
            composable<ReviewTabRoute> {
                ReviewTabScreen(space = space, indexes = indexes, onRetry = onRetrySpace)
            }
        }
    }
}

/** 切换 Tab：保存并恢复各自的局部状态，避免返回栈里堆积重复条目。 */
private fun NavHostController.navigateToTab(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** 当前目的地是否属于某个 Tab（含它未来 push 出的子页面）。 */
private fun NavDestination?.inTab(route: Any): Boolean =
    this?.hierarchy?.any { it.hasRoute(route::class) } == true
