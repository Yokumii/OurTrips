package cn.yokumi.ourtrips.feature.root

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import cn.yokumi.ourtrips.core.designsystem.LocalFloatingChromeInsets
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.model.DEFAULT_PLAYBACK_BOTTOM_INSET_DP
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SessionState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.feature.calendar.CalendarFocusRequest
import cn.yokumi.ourtrips.feature.calendar.CalendarTabScreen
import cn.yokumi.ourtrips.feature.editor.SpaceSettingsTab
import cn.yokumi.ourtrips.feature.map.MapTabBindings
import cn.yokumi.ourtrips.feature.map.MapTabScreen
import cn.yokumi.ourtrips.feature.playback.TripPlaybackOverlay
import cn.yokumi.ourtrips.feature.review.ReviewTabBindings
import cn.yokumi.ourtrips.feature.review.ReviewTabScreen
import cn.yokumi.ourtrips.feature.trips.TripDetailScreen
import cn.yokumi.ourtrips.feature.trips.TripsTabScreen
import kotlinx.coroutines.flow.MutableStateFlow

private val FLOATING_TOP_BAR_CLEARANCE = 56.dp
private val FLOATING_BOTTOM_DOCK_HEIGHT = 58.dp
private val FLOATING_BOTTOM_DOCK_MARGIN = 10.dp
private val FLOATING_BOTTOM_DOCK_CLEARANCE = FLOATING_BOTTOM_DOCK_HEIGHT + FLOATING_BOTTOM_DOCK_MARGIN + 10.dp
private const val TAB_ENTER_TRANSITION_MS = 180
private const val TAB_EXIT_TRANSITION_MS = 150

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
 * 登录后的主界面外壳（对齐 DESIGN.md 暖纸编辑风与 iOS 26 悬浮玻璃壳层）：
 * - 地图 Tab 为全出血画布，顶部的空间切换胶囊、用户头像与底部的悬浮胶囊导航栏均浮于地图之上；
 * - 旅程 / 日历 / 回顾 Tab 顶部采用紧凑暖纸细描边顶栏，底部同样悬浮胶囊导航栏；
 * - 进入子页面时隐藏外层顶栏与底栏，由子页面自身接管窗口边距。
 */
@Composable
internal fun MainShell(
    session: SessionState,
    space: ActiveSpaceState,
    onLogout: () -> Unit,
    onRetrySpace: () -> Unit,
    onSwitchSpace: (String) -> Unit,
    mapTab: MapTabBindings,
    modifier: Modifier = Modifier,
    modals: ShellModalBindings = ShellModalBindings(),
    actions: ShellContentActions = ShellContentActions(),
    playback: ShellPlaybackBindings = ShellPlaybackBindings(),
    isPickingCoordinate: Boolean = false,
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
    val isMapHome = currentDestination == null || currentDestination.hasRoute<MapHomeRoute>()
    // 快照不变时复用同一份查找表，供各 Tab 读取。
    val indexes = space.snapshot?.let { snapshot -> remember(snapshot) { SnapshotIndexes(snapshot) } }
    var calendarFocusRequest by remember { mutableStateOf<CalendarFocusRequest?>(null) }
    val playbackBottomInsetDpFlow = remember { MutableStateFlow(DEFAULT_PLAYBACK_BOTTOM_INSET_DP) }

    val systemDark = isSystemInDarkTheme()
    val hasMapboxToken = space.snapshot?.effectiveMapboxToken?.trim()?.isNotEmpty() == true
    val isMapCanvasDark = if (hasMapboxToken) {
        mapTab.settings.isMapDark(systemDark = systemDark)
    } else {
        systemDark
    }
    val floatingChromeDark = if (isMapHome) isMapCanvasDark else systemDark

    LaunchedEffect(isPickingCoordinate) {
        if (isPickingCoordinate) {
            navController.navigateToTab(MapTabRoute)
            navController.popBackStack(MapHomeRoute, inclusive = false)
        }
    }

    LaunchedEffect(playback.isActive) {
        if (playback.isActive) {
            val activeTab = mainTabs.firstOrNull { navController.currentDestination.inTab(it.route) }
            if (activeTab != null && activeTab.route != MapTabRoute) {
                navController.popBackStack(activeTab.homeRoute, inclusive = false)
            }
            navController.navigateToTab(MapTabRoute)
            navController.popBackStack(MapHomeRoute, inclusive = false)
        } else {
            playbackBottomInsetDpFlow.value = DEFAULT_PLAYBACK_BOTTOM_INSET_DP
        }
    }

    fun openCalendarDate(dateKey: String) {
        val nextRevision = (calendarFocusRequest?.revision ?: 0) + 1
        calendarFocusRequest = CalendarFocusRequest(revision = nextRevision, dateKey = dateKey)
        navController.navigateToTab(CalendarTabRoute)
        navController.popBackStack(CalendarHomeRoute, inclusive = false)
    }

    val mapFloatingChromeInsets = remember {
        PaddingValues(top = FLOATING_TOP_BAR_CLEARANCE, bottom = FLOATING_BOTTOM_DOCK_CLEARANCE)
    }
    val nonMapFloatingChromeInsets = remember {
        PaddingValues(bottom = FLOATING_BOTTOM_DOCK_CLEARANCE)
    }
    val detailChromeInsets = remember { PaddingValues(0.dp) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // 地图层常驻在底层保活，切 Tab 或进入详情页时不销毁底层 MapView，避免再次切回时重载黑屏并保留相机视角。
        CompositionLocalProvider(LocalFloatingChromeInsets provides mapFloatingChromeInsets) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (isMapHome) Modifier else Modifier.clearAndSetSemantics {}),
            ) {
                MapTabScreen(
                    space = space,
                    indexes = indexes,
                    bindings = mapTab,
                    onRetry = onRetrySpace,
                    isActive = isMapHome,
                    onOpenTripDetail = { tripId -> navController.navigate(MapTripDetailRoute(tripId)) },
                    onOpenLightbox = actions.onOpenLightbox,
                    isSeedingDemo = actions.isSeedingDemo,
                    onSeedDemo = actions.onSeedDemo,
                    isPickingCoordinate = isPickingCoordinate,
                    onPickCoordinate = actions.onPickCoordinate,
                    onCancelPickCoordinate = actions.onCancelPickCoordinate,
                    currentUserId = session.user?.id.orEmpty(),
                    onAddMomentAtPlace = actions.onOpenNewMoment,
                    onDeletePlace = actions.onDeletePlace,
                    onEditMoment = actions.onEditMoment,
                    onDeleteMoment = actions.onDeleteMoment,
                    playbackOverlayFlow = playback.overlayFlow,
                    playbackBottomInsetDpFlow = playbackBottomInsetDpFlow,
                    onStartPlayback = actions.onStartPlayback,
                )
            }
        }

        // NavHost 始终占满全屏，各非地图顶层页面自带顶部栏，切换 Tab 时不会因外部顶栏增删导致布局跳变。
        NavHost(
            navController = navController,
            startDestination = MapTabRoute,
            enterTransition = { fadeIn(tween(TAB_ENTER_TRANSITION_MS)) },
            exitTransition = { fadeOut(tween(TAB_EXIT_TRANSITION_MS)) },
            popEnterTransition = { fadeIn(tween(TAB_ENTER_TRANSITION_MS)) },
            popExitTransition = { fadeOut(tween(TAB_EXIT_TRANSITION_MS)) },
            modifier = Modifier.fillMaxSize(),
        ) {
            navigation<MapTabRoute>(startDestination = MapHomeRoute) {
                composable<MapHomeRoute> {
                    // 透明占位：由底层常驻的 MapTabScreen 承接画面与手势。
                    Box(modifier = Modifier.fillMaxSize())
                }
                composable<MapTripDetailRoute> { entry ->
                    val detail = entry.toRoute<MapTripDetailRoute>()
                    OpaqueDetailContainer(chromeInsets = detailChromeInsets) {
                        TripDetailScreen(
                            space = space,
                            indexes = indexes,
                            tripId = detail.tripId,
                            onBack = {
                                if (navController.currentDestination?.hasRoute<MapTripDetailRoute>() == true) {
                                    navController.popBackStack()
                                }
                            },
                            onOpenLightbox = actions.onOpenLightbox,
                            currentUserId = session.user?.id.orEmpty(),
                            onAddBill = actions.onOpenBillEditor,
                            onDeleteBill = actions.onDeleteBill,
                            onEditMoment = actions.onEditMoment,
                            onDeleteMoment = actions.onDeleteMoment,
                            onEditTrip = actions.onOpenTripEditor,
                            onStartPlayback = actions.onStartPlayback,
                        )
                    }
                }
            }
            navigation<TripsTabRoute>(startDestination = TripsHomeRoute) {
                composable<TripsHomeRoute> {
                    NonMapTabContainer(
                        session = session,
                        space = space,
                        onSwitchSpace = onSwitchSpace,
                        onLogout = onLogout,
                        actions = actions,
                        chromeInsets = nonMapFloatingChromeInsets,
                    ) {
                        TripsTabScreen(
                            space = space,
                            indexes = indexes,
                            onOpenTrip = { tripId -> navController.navigate(TripDetailRoute(tripId)) },
                            onRefresh = onRetrySpace,
                            onCreateTrip = actions.onOpenTripEditor?.let { open -> { open(null) } },
                            isSyncingRoutes = actions.isSyncingRoutes,
                            onSyncRoutes = actions.onSyncRoutes,
                        )
                    }
                }
                composable<TripDetailRoute> { entry ->
                    val detail = entry.toRoute<TripDetailRoute>()
                    OpaqueDetailContainer(chromeInsets = detailChromeInsets) {
                        TripDetailScreen(
                            space = space,
                            indexes = indexes,
                            tripId = detail.tripId,
                            onBack = {
                                if (navController.currentDestination?.hasRoute<TripDetailRoute>() == true) {
                                    navController.popBackStack()
                                }
                            },
                            onOpenLightbox = actions.onOpenLightbox,
                            currentUserId = session.user?.id.orEmpty(),
                            onAddBill = actions.onOpenBillEditor,
                            onDeleteBill = actions.onDeleteBill,
                            onEditMoment = actions.onEditMoment,
                            onDeleteMoment = actions.onDeleteMoment,
                            onEditTrip = actions.onOpenTripEditor,
                            onStartPlayback = actions.onStartPlayback,
                        )
                    }
                }
            }
            navigation<CalendarTabRoute>(startDestination = CalendarHomeRoute) {
                composable<CalendarHomeRoute> {
                    NonMapTabContainer(
                        session = session,
                        space = space,
                        onSwitchSpace = onSwitchSpace,
                        onLogout = onLogout,
                        actions = actions,
                        chromeInsets = nonMapFloatingChromeInsets,
                    ) {
                        CalendarTabScreen(
                            space = space,
                            indexes = indexes,
                            onOpenTrip = { tripId -> navController.navigate(CalendarTripDetailRoute(tripId)) },
                            onRefresh = onRetrySpace,
                            focusRequest = calendarFocusRequest,
                            onOpenLightbox = actions.onOpenLightbox,
                            currentUserId = session.user?.id.orEmpty(),
                            onDeleteBill = actions.onDeleteBill,
                            onEditMoment = actions.onEditMoment,
                            onDeleteMoment = actions.onDeleteMoment,
                        )
                    }
                }
                composable<CalendarTripDetailRoute> { entry ->
                    val detail = entry.toRoute<CalendarTripDetailRoute>()
                    OpaqueDetailContainer(chromeInsets = detailChromeInsets) {
                        TripDetailScreen(
                            space = space,
                            indexes = indexes,
                            tripId = detail.tripId,
                            onBack = {
                                if (navController.currentDestination?.hasRoute<CalendarTripDetailRoute>() == true) {
                                    navController.popBackStack()
                                }
                            },
                            onOpenLightbox = actions.onOpenLightbox,
                            currentUserId = session.user?.id.orEmpty(),
                            onAddBill = actions.onOpenBillEditor,
                            onDeleteBill = actions.onDeleteBill,
                            onEditMoment = actions.onEditMoment,
                            onDeleteMoment = actions.onDeleteMoment,
                            onEditTrip = actions.onOpenTripEditor,
                            onStartPlayback = actions.onStartPlayback,
                        )
                    }
                }
            }
            navigation<ReviewTabRoute>(startDestination = ReviewHomeRoute) {
                composable<ReviewHomeRoute> {
                    NonMapTabContainer(
                        session = session,
                        space = space,
                        onSwitchSpace = onSwitchSpace,
                        onLogout = onLogout,
                        actions = actions,
                        chromeInsets = nonMapFloatingChromeInsets,
                    ) {
                        reviewTabContent(
                            space,
                            { tripId -> navController.navigate(ReviewTripDetailRoute(tripId)) },
                            ::openCalendarDate,
                            onRetrySpace,
                        )
                    }
                }
                composable<ReviewTripDetailRoute> { entry ->
                    val detail = entry.toRoute<ReviewTripDetailRoute>()
                    OpaqueDetailContainer(chromeInsets = detailChromeInsets) {
                        TripDetailScreen(
                            space = space,
                            indexes = indexes,
                            tripId = detail.tripId,
                            onBack = {
                                if (navController.currentDestination?.hasRoute<ReviewTripDetailRoute>() == true) {
                                    navController.popBackStack()
                                }
                            },
                            onOpenLightbox = actions.onOpenLightbox,
                            currentUserId = session.user?.id.orEmpty(),
                            onAddBill = actions.onOpenBillEditor,
                            onDeleteBill = actions.onDeleteBill,
                            onEditMoment = actions.onEditMoment,
                            onDeleteMoment = actions.onDeleteMoment,
                            onEditTrip = actions.onOpenTripEditor,
                            onStartPlayback = actions.onStartPlayback,
                        )
                    }
                }
            }
        }

        // 逐站回放覆盖层（位于地图画布上方、全局模态下方；回放期间隐藏常规悬浮顶/底栏）。
        if (playback.isActive && isMapHome) {
            TripPlaybackOverlay(
                uiStateFlow = playback.uiStateFlow,
                slideProgressFlow = playback.slideProgressFlow,
                isMapCanvasDark = isMapCanvasDark,
                supports3DFlyover = hasMapboxToken && mapTab.settings.style.isStandard3D,
                actions = playback.actions,
                onOpenLightbox = { media, index ->
                    playback.onPauseForLightbox()
                    actions.onOpenLightbox(media, index)
                },
                onOpenCalendarDate = { dateKey ->
                    playback.actions.onClose()
                    openCalendarDate(dateKey)
                },
                onBottomInsetMeasured = { heightDp ->
                    if (heightDp > 0f) {
                        playbackBottomInsetDpFlow.value = heightDp
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // 地图首页：悬浮玻璃顶栏（空间切换胶囊 + 用户头像）直接浮在全出血地图上方。
        if (isTopLevel && isMapHome && !playback.isActive) {
            OurTripsTheme(darkTheme = floatingChromeDark) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    SpaceSwitcherMenu(
                        currentSlug = space.slug,
                        spaces = session.spaces,
                        onSwitchSpace = onSwitchSpace,
                        floating = true,
                        onOpenSpaceSettings = actions.onOpenSpaceSettings,
                    )
                    Spacer(Modifier.weight(1f))
                    val openNewMoment = actions.onOpenNewMoment
                    if (openNewMoment != null && !isPickingCoordinate) {
                        Surface(
                            onClick = { openNewMoment(null) },
                            enabled = space.isActiveSpaceReady,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            shadowElevation = 6.dp,
                            tonalElevation = 0.dp,
                            modifier = Modifier.height(38.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 13.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = stringResource(R.string.map_new_moment_button),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    session.user?.let { user ->
                        UserAvatarMenu(
                            user = user,
                            onLogout = onLogout,
                            floating = true,
                            isActiveSpaceReady = space.isActiveSpaceReady,
                            onOpenTripEditor = actions.onOpenTripEditor?.let { open -> { open(null) } },
                            onOpenBillEditor = actions.onOpenBillEditor?.let { open -> { open(null) } },
                            onOpenSpaceSettings = actions.onOpenSpaceSettings?.let { open ->
                                { open(SpaceSettingsTab.GENERAL) }
                            },
                        )
                    }
                }
            }
        }

        // 悬浮玻璃胶囊底栏（对齐 iOS 26 悬浮 TabView 与 DESIGN.md 悬浮玻璃规范）。
        if (isTopLevel && !playback.isActive) {
            OurTripsTheme(darkTheme = floatingChromeDark) {
                EditorialBottomTabBar(
                    currentDestination = currentDestination,
                    onSelectTab = { tab, alreadySelected ->
                        if (alreadySelected) {
                            navController.popBackStack(tab.homeRoute, inclusive = false)
                        } else {
                            navController.navigateToTab(tab.route)
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp)
                        .padding(bottom = FLOATING_BOTTOM_DOCK_MARGIN),
                )
            }
        }

        val currentSpace = space.snapshot?.space ?: session.spaces.firstOrNull { it.slug == space.slug }
        ModalHost(
            bindings = modals,
            currentSpace = currentSpace,
            currentMembers = space.snapshot?.members.orEmpty(),
            currentUser = session.user,
            currentTrips = space.snapshot?.trips.orEmpty(),
            currentPlaces = space.snapshot?.places.orEmpty(),
            availableYears = indexes?.availableYears.orEmpty(),
        )
    }
}

/** 非地图顶层页面容器：自带暖纸细描边顶栏与不透明背景，避免切 Tab 时的顶栏跳变并阻断触摸穿透至底层地图。 */
@Composable
private fun NonMapTabContainer(
    session: SessionState,
    space: ActiveSpaceState,
    onSwitchSpace: (String) -> Unit,
    onLogout: () -> Unit,
    actions: ShellContentActions,
    chromeInsets: PaddingValues,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .pointerInput(Unit) {},
    ) {
        EditorialTopChromeBar(
            session = session,
            space = space,
            onSwitchSpace = onSwitchSpace,
            onLogout = onLogout,
            onOpenTripEditor = actions.onOpenTripEditor?.let { open -> { open(null) } },
            onOpenBillEditor = actions.onOpenBillEditor?.let { open -> { open(null) } },
            onOpenSpaceSettings = actions.onOpenSpaceSettings,
        )
        CompositionLocalProvider(LocalFloatingChromeInsets provides chromeInsets) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                content()
            }
        }
    }
}

/** 详情子页不透明容器：遮盖底层常驻地图并阻断手势穿透。 */
@Composable
private fun OpaqueDetailContainer(chromeInsets: PaddingValues, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFloatingChromeInsets provides chromeInsets) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .pointerInput(Unit) {},
        ) {
            content()
        }
    }
}

/** 非地图顶层页面共用的暖纸编辑风紧凑顶栏。 */
@Composable
private fun EditorialTopChromeBar(
    session: SessionState,
    space: ActiveSpaceState,
    onSwitchSpace: (String) -> Unit,
    onLogout: () -> Unit,
    onOpenTripEditor: (() -> Unit)? = null,
    onOpenBillEditor: (() -> Unit)? = null,
    onOpenSpaceSettings: ((SpaceSettingsTab) -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 16.dp),
        ) {
            SpaceSwitcherMenu(
                currentSlug = space.slug,
                spaces = session.spaces,
                onSwitchSpace = onSwitchSpace,
                floating = false,
                onOpenSpaceSettings = onOpenSpaceSettings,
            )
            Spacer(Modifier.weight(1f))
            session.user?.let { user ->
                UserAvatarMenu(
                    user = user,
                    onLogout = onLogout,
                    floating = false,
                    isActiveSpaceReady = space.isActiveSpaceReady,
                    onOpenTripEditor = onOpenTripEditor,
                    onOpenBillEditor = onOpenBillEditor,
                    onOpenSpaceSettings = onOpenSpaceSettings?.let { open ->
                        { open(SpaceSettingsTab.GENERAL) }
                    },
                )
            }
        }
        HorizontalDivider(
            thickness = 0.75.dp,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

/** 悬浮玻璃胶囊底部导航栏：替代厚重且带默认紫调的 Material 3 `NavigationBar`。 */
@Composable
private fun EditorialBottomTabBar(
    currentDestination: NavDestination?,
    onSelectTab: (MainTabSpec, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OurTripsThemeDefaults.colors
    Surface(
        shape = CircleShape,
        color = colors.glass,
        border = BorderStroke(1.dp, colors.glassBorder),
        shadowElevation = 10.dp,
        tonalElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .height(FLOATING_BOTTOM_DOCK_HEIGHT),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .selectableGroup()
                .padding(4.dp),
        ) {
            for (tab in mainTabs) {
                val selected = currentDestination.inTab(tab.route)
                val pillBg by animateColorAsState(
                    targetValue = if (selected) colors.bubbleFill else Color.Transparent,
                    animationSpec = tween(durationMillis = 160),
                    label = "tabPillBg",
                )
                val contentColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.tertiary
                    },
                    animationSpec = tween(durationMillis = 160),
                    label = "tabContentColor",
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(pillBg, CircleShape)
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onSelectTab(tab, selected) },
                        ),
                ) {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(tab.labelRes),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            lineHeight = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = contentColor,
                        maxLines = 1,
                    )
                }
            }
        }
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
