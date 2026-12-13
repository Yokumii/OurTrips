package cn.yokumi.ourtrips.feature.root

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.designsystem.isSystemReducedMotion
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SessionState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.feature.auth.AuthScreen
import cn.yokumi.ourtrips.feature.auth.AuthViewModel
import cn.yokumi.ourtrips.feature.editor.BillEditorActions
import cn.yokumi.ourtrips.feature.editor.MomentEditorActions
import cn.yokumi.ourtrips.feature.editor.SpaceSettingsActions
import cn.yokumi.ourtrips.feature.editor.TripEditorActions
import cn.yokumi.ourtrips.feature.map.MapTabBindings
import cn.yokumi.ourtrips.feature.map.MapViewModel
import cn.yokumi.ourtrips.feature.playback.PlaybackUiActions
import cn.yokumi.ourtrips.feature.playback.TripPlaybackViewModel
import cn.yokumi.ourtrips.feature.playback.export.TripVideoExportSheet
import cn.yokumi.ourtrips.feature.review.ReviewTabBindings
import cn.yokumi.ourtrips.feature.review.ReviewTabScreen
import cn.yokumi.ourtrips.feature.review.ReviewViewModel
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val COLD_LAUNCH_SPLASH_MIN_MS = 1120L
private const val COLD_LAUNCH_SPLASH_REDUCED_MOTION_MS = 320L
private const val SPLASH_EXIT_DURATION_MS = 360

/**
 * 应用根界面：收集会话与空间状态，推导当前阶段并同步到根导航图，全局提示转成 Snackbar。
 * 本入口持有 Hilt 的 [RootViewModel]，可直接在 Activity 的 setContent 里使用。
 */
@Composable
fun OurTripsApp(modifier: Modifier = Modifier, viewModel: RootViewModel = hiltViewModel()) {
    val sessionState by viewModel.sessionState.collectAsStateWithLifecycle()
    val spaceState by viewModel.spaceState.collectAsStateWithLifecycle()
    val sessionRevision by viewModel.sessionRevision.collectAsStateWithLifecycle()

    OurTripsRoot(
        sessionState = sessionState,
        spaceState = spaceState,
        sessionRevision = sessionRevision,
        messages = viewModel.messages,
        onRetrySpace = viewModel::retrySpaceLoad,
        onLogout = viewModel::logout,
        onSwitchSpace = viewModel::selectSpace,
        holdSplashIntro = true,
        modifier = modifier,
    )
}

/**
 * 纯 UI 的根界面：所有状态与动作都由参数传入，便于预览和测试。
 */
@Composable
internal fun OurTripsRoot(
    sessionState: SessionState,
    spaceState: ActiveSpaceState,
    sessionRevision: Int,
    messages: Flow<AppMessage>,
    onRetrySpace: () -> Unit,
    onLogout: () -> Unit,
    onSwitchSpace: (String) -> Unit,
    modifier: Modifier = Modifier,
    // 生产冷启动保留一次完整 Orbit 动效节拍并平滑淡出至目标页；测试与预览默认关闭以保持确定性。
    holdSplashIntro: Boolean = false,
    // 登录页的内容槽：默认用 Hilt 接线的 AuthViewModel；测试环境没有 Hilt 宿主，可传入替身。
    authContent: @Composable () -> Unit = {
        val viewModel: AuthViewModel = hiltViewModel()
        val authState by viewModel.uiState.collectAsStateWithLifecycle()
        AuthScreen(
            session = sessionState,
            isSubmitting = authState.isSubmitting,
            error = authState.error ?: sessionState.bootError,
            onLogin = viewModel::login,
        )
    },
    // 主界面的内容槽：Hilt 接线 AppShellViewModel（全局模态）、MapViewModel（地图 Tab），
    // ReviewViewModel 下沉至回顾 Tab 路由内容槽内按需创建与收集。
    mainShellContent: @Composable () -> Unit = {
        val shellViewModel: AppShellViewModel = hiltViewModel()
        val mapViewModel: MapViewModel = hiltViewModel()
        val playbackViewModel: TripPlaybackViewModel = hiltViewModel()
        val shellState by shellViewModel.uiState.collectAsStateWithLifecycle()
        val isPlaybackActive by playbackViewModel.isActive.collectAsStateWithLifecycle()
        val spaceSettingsState by shellViewModel.spaceSettings.state.collectAsStateWithLifecycle()
        val isSeedingDemo by shellViewModel.spaceSettings.isSeedingDemo.collectAsStateWithLifecycle()
        val billEditorState by shellViewModel.tripsAndBills.billEditor.collectAsStateWithLifecycle()
        val tripEditorState by shellViewModel.tripsAndBills.tripEditor.collectAsStateWithLifecycle()
        val isSyncingRoutes by shellViewModel.tripsAndBills.isSyncingRoutes.collectAsStateWithLifecycle()
        val isPickingCoordinate by remember(shellViewModel) {
            shellViewModel.moments.draft
                .map { it?.isSuspendedForMapPick == true }
                .distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = false)

        val existingSpace = shellState.invitePreview.preview?.let { preview ->
            shellViewModel.existingSpaceFor(preview)
        }
        val mapTab = assembleMapBindings(mapViewModel)
        val spaceSettingsActions = remember(shellViewModel, onLogout) {
            SpaceSettingsActions(
                onSelectTab = shellViewModel.spaceSettings::selectTab,
                onSaveGeneral = shellViewModel.spaceSettings::saveGeneral,
                onCreateInvite = shellViewModel.spaceSettings::createInvite,
                onRevokeInvite = shellViewModel.spaceSettings::revokeInvite,
                onRemoveMember = shellViewModel.spaceSettings::removeMember,
                onCreateOrganization = shellViewModel.spaceSettings::createOrganization,
                onJoinByCode = shellViewModel.spaceSettings::joinOrganizationByCode,
                onSeedDemo = { shellViewModel.spaceSettings.seedDemo(dismissSettingsOnSuccess = true) },
                onShowFeedback = shellViewModel.spaceSettings::showFeedback,
                onLogout = {
                    shellViewModel.spaceSettings.dismiss()
                    onLogout()
                },
                onDismiss = shellViewModel.spaceSettings::dismiss,
            )
        }
        val billEditorActions = remember(shellViewModel) {
            BillEditorActions(
                onSave = shellViewModel.tripsAndBills::saveBill,
                onDismiss = shellViewModel.tripsAndBills::dismissBillEditor,
            )
        }
        val momentEditorActions = remember(shellViewModel) {
            MomentEditorActions(
                onUpdate = shellViewModel.moments::updateDraft,
                onPickPhotos = shellViewModel.moments::uploadPhotos,
                onRemoveMedia = shellViewModel.moments::removeMedia,
                onStartMapPick = shellViewModel.moments::startMapCoordinatePick,
                onSave = shellViewModel.moments::save,
                onDismiss = shellViewModel.moments::dismiss,
            )
        }
        val tripEditorActions = remember(shellViewModel) {
            TripEditorActions(
                onCreate = shellViewModel.tripsAndBills::createTrip,
                onUpdate = shellViewModel.tripsAndBills::updateTrip,
                onDelete = shellViewModel.tripsAndBills::deleteTrip,
                onDismiss = shellViewModel.tripsAndBills::dismissTripEditor,
            )
        }
        val modals = ShellModalBindings(
            invite = shellState.invite,
            invitePreview = shellState.invitePreview,
            existingSpace = existingSpace,
            onDismissInvite = shellViewModel::dismissInvite,
            onAcceptInvite = shellViewModel::acceptInvite,
            onEnterExistingSpace = shellViewModel::enterExistingSpace,
            lightbox = shellState.lightbox,
            onDismissLightbox = {
                shellViewModel.dismissLightbox()
                playbackViewModel.resumeAfterLightboxIfNeeded()
            },
            spaceSettings = spaceSettingsState,
            spaceSettingsActions = spaceSettingsActions,
            billEditor = billEditorState,
            billEditorActions = billEditorActions,
            momentDraftFlow = shellViewModel.moments.draft,
            momentEditorActions = momentEditorActions,
            tripEditor = tripEditorState,
            tripEditorActions = tripEditorActions,
        )
        val contentActions = ShellContentActions(
            onOpenLightbox = shellViewModel::openLightbox,
            onOpenSpaceSettings = shellViewModel.spaceSettings::open,
            onOpenBillEditor = { tripId -> shellViewModel.tripsAndBills.openBillEditor(defaultTripId = tripId) },
            onDeleteBill = shellViewModel.tripsAndBills::deleteBill,
            onOpenNewMoment = { placeId -> shellViewModel.moments.openNew(defaultPlaceId = placeId) },
            onEditMoment = shellViewModel.moments::openEdit,
            onDeleteMoment = shellViewModel.moments::deleteMoment,
            onDeletePlace = shellViewModel.moments::deletePlace,
            onPickCoordinate = { latLng ->
                shellViewModel.moments.finishMapCoordinatePick(latLng.latitude, latLng.longitude)
            },
            onCancelPickCoordinate = shellViewModel.moments::cancelMapCoordinatePick,
            onOpenTripEditor = shellViewModel.tripsAndBills::openTripEditor,
            onStartPlayback = { tripId, startMomentId ->
                mapViewModel.setYear(null)
                playbackViewModel.start(
                    tripId = tripId,
                    startMomentId = startMomentId,
                )
            },
            isSyncingRoutes = isSyncingRoutes,
            onSyncRoutes = shellViewModel.tripsAndBills::syncRoutes,
            isSeedingDemo = isSeedingDemo,
            onSeedDemo = { shellViewModel.spaceSettings.seedDemo(dismissSettingsOnSuccess = false) },
        )
        var exportingVideoTrip by remember { mutableStateOf<TripDTO?>(null) }
        val playbackActions = remember(playbackViewModel) {
            PlaybackUiActions(
                onTogglePlayPause = playbackViewModel::togglePlayPause,
                onReplay = playbackViewModel::replay,
                onNextSlide = playbackViewModel::nextSlide,
                onPreviousSlide = playbackViewModel::previousSlide,
                onStepDay = playbackViewModel::stepDay,
                onJumpToSlide = playbackViewModel::jumpToSlide,
                onSelectPhoto = playbackViewModel::selectPhoto,
                onStepPhoto = playbackViewModel::stepPhoto,
                onCycleSpeed = playbackViewModel::cycleSpeed,
                onToggleFlyover = playbackViewModel::toggleFlyover,
                onSetStagePresentation = playbackViewModel::setStagePresentation,
                onSetCardCollapsed = playbackViewModel::setCardCollapsed,
                onPauseForBackground = playbackViewModel::pauseForBackground,
                onExportVideo = {
                    val currentTrip = playbackViewModel.uiState.value?.trip
                    if (currentTrip != null) {
                        playbackViewModel.pauseForBackground()
                        exportingVideoTrip = currentTrip
                    }
                },
                onClose = playbackViewModel::stop,
            )
        }
        val playbackBindings = ShellPlaybackBindings(
            isActive = isPlaybackActive,
            overlayFlow = playbackViewModel.mapOverlay,
            uiStateFlow = playbackViewModel.uiState,
            slideProgressFlow = playbackViewModel.slideProgress,
            actions = playbackActions,
            onPauseForLightbox = playbackViewModel::pauseForLightbox,
        )
        MainShell(
            session = sessionState,
            space = spaceState,
            onLogout = onLogout,
            onRetrySpace = onRetrySpace,
            onSwitchSpace = onSwitchSpace,
            mapTab = mapTab,
            modals = modals,
            actions = contentActions,
            playback = playbackBindings,
            isPickingCoordinate = isPickingCoordinate,
            reviewTabContent = { currentSpace, onOpenTrip, onOpenCalendarDate, onRefresh ->
                val reviewViewModel: ReviewViewModel = hiltViewModel()
                val reviewTab = assembleReviewBindings(reviewViewModel)
                ReviewTabScreen(
                    space = currentSpace,
                    bindings = reviewTab,
                    onOpenTrip = onOpenTrip,
                    onOpenCalendarDate = onOpenCalendarDate,
                    onRefresh = onRefresh,
                )
            },
        )
        val exportTrip = exportingVideoTrip
        val exportSnapshot = spaceState.snapshot
        if (exportTrip != null && exportSnapshot != null) {
            val systemDark = isSystemInDarkTheme()
            val isMapDark = mapTab.settings.isMapDark(systemDark = systemDark)
            TripVideoExportSheet(
                trip = exportTrip,
                snapshot = exportSnapshot,
                availableYears = SnapshotIndexes.availableYears(exportSnapshot),
                mapSettings = mapTab.settings,
                isMapDark = isMapDark,
                onDismiss = { exportingVideoTrip = null },
                onShowMessage = mapViewModel::showMessage,
            )
        }
    },
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentPhase = backStackEntry?.let(::phaseOf)
    val desiredPhase = rootPhaseFor(sessionState, sessionRevision)

    LaunchedEffect(desiredPhase, currentPhase) {
        if (currentPhase != null && desiredPhase != currentPhase) {
            navController.navigate(desiredPhase.destination()) {
                // 每个阶段独占返回栈：主界面上按返回键直接退出应用，而不是回到闪屏。
                popUpTo(navController.graph.id) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val reduceMotion = remember(context) { isSystemReducedMotion(context) }
    var splashIntroCompleted by rememberSaveable { mutableStateOf(!holdSplashIntro) }
    var splashDismissed by rememberSaveable { mutableStateOf(!holdSplashIntro) }

    LaunchedEffect(holdSplashIntro, reduceMotion) {
        if (!holdSplashIntro || splashIntroCompleted) return@LaunchedEffect
        val minMs = if (reduceMotion) COLD_LAUNCH_SPLASH_REDUCED_MOTION_MS else COLD_LAUNCH_SPLASH_MIN_MS
        delay(minMs.milliseconds)
        splashIntroCompleted = true
    }

    LaunchedEffect(holdSplashIntro, splashIntroCompleted, sessionState.isBooting) {
        if (holdSplashIntro && splashIntroCompleted && !sessionState.isBooting && !splashDismissed) {
            splashDismissed = true
        }
    }

    LaunchedEffect(messages) {
        messages.collect { message ->
            snackbarHostState.showSnackbar(
                message = message.resolve(context),
                duration = SnackbarDuration.Short,
            )
        }
    }

    val showSplashOverlay = holdSplashIntro && (!splashDismissed || sessionState.isBooting)

    // 外层承载根导航、冷启动闪屏覆盖层与全局 Snackbar；窗口边距由内部界面各自处理。
    Box(modifier = modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = LaunchRoute,
            modifier = Modifier.fillMaxSize(),
        ) {
            composable<LaunchRoute> {
                if (holdSplashIntro) {
                    // 闪屏内容由上层平滑淡出覆盖层统一绘制，避免底图重复叠加。
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                    )
                } else {
                    LaunchScreen(showSyncCaption = true)
                }
            }
            composable<AuthRoute> {
                authContent()
            }
            composable<MainRoute> {
                // 路由参数（会话代序）变化时导航会重建本条目，主界面及其模态、各 Tab 状态随之重置。
                mainShellContent()
            }
        }
        AnimatedVisibility(
            visible = showSplashOverlay,
            enter = EnterTransition.None,
            exit = fadeOut(animationSpec = tween(SPLASH_EXIT_DURATION_MS)) +
                scaleOut(
                    targetScale = if (reduceMotion) 1f else 1.04f,
                    animationSpec = tween(SPLASH_EXIT_DURATION_MS),
                ),
            modifier = Modifier.fillMaxSize(),
        ) {
            LaunchScreen(showSyncCaption = splashIntroCompleted && sessionState.isBooting)
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 78.dp),
        ) { data ->
            Snackbar(
                snackbarData = data,
                shape = RoundedCornerShape(14.dp),
                containerColor = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            )
        }
    }
}

/** 把地图 Tab 的 ViewModel 状态组装成纯参数绑定。 */
@Composable
private fun assembleMapBindings(viewModel: MapViewModel): MapTabBindings {
    val selectedYear by viewModel.selectedYear.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val fogResult by viewModel.fogResult.collectAsStateWithLifecycle()
    val cities by viewModel.cities.collectAsStateWithLifecycle()
    return MapTabBindings(
        selectedYear = selectedYear,
        settings = settings,
        fogResult = fogResult,
        cities = cities,
        onSetYear = viewModel::setYear,
        onUpdateSettings = viewModel::updateSettings,
        onResetSettings = viewModel::resetSettings,
        onShowMessage = viewModel::showMessage,
    )
}

/** 把回顾 Tab 的 ViewModel 状态组装成纯参数绑定。 */
@Composable
private fun assembleReviewBindings(viewModel: ReviewViewModel): ReviewTabBindings {
    val reviewState by viewModel.reviewState.collectAsStateWithLifecycle()
    val cities by viewModel.cities.collectAsStateWithLifecycle()
    return ReviewTabBindings(
        reviewState = reviewState,
        cities = cities,
        onSetYear = viewModel::setYear,
        onShowMessage = viewModel::showMessage,
    )
}

private fun RootPhase.destination(): Any = when (this) {
    RootPhase.Launch -> LaunchRoute
    RootPhase.Auth -> AuthRoute
    is RootPhase.Main -> MainRoute(revision)
}

private fun phaseOf(entry: NavBackStackEntry): RootPhase? = when {
    entry.destination.hasRoute<LaunchRoute>() -> RootPhase.Launch
    entry.destination.hasRoute<AuthRoute>() -> RootPhase.Auth
    entry.destination.hasRoute<MainRoute>() -> RootPhase.Main(entry.toRoute<MainRoute>().revision)
    else -> null
}
