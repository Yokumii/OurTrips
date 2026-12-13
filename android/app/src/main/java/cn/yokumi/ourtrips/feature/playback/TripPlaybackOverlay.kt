package cn.yokumi.ourtrips.feature.playback

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.designsystem.YearPaletteDefaultColor
import cn.yokumi.ourtrips.core.designsystem.parseHexColor
import cn.yokumi.ourtrips.core.model.MediaDTO
import kotlinx.coroutines.flow.StateFlow

/**
 * 逐站回放覆盖层入口：在叶子层收集低频 [uiStateFlow]，并将高频 [slideProgressFlow] 以只读 lambda 透传至进度条 Draw 阶段，
 * 避免 30fps 进度更新触发外层 `MainShell` 及卡片整树重组。
 */
@Composable
internal fun TripPlaybackOverlay(
    uiStateFlow: StateFlow<TripPlaybackUiState?>,
    slideProgressFlow: StateFlow<Float>,
    isMapCanvasDark: Boolean,
    supports3DFlyover: Boolean,
    actions: PlaybackUiActions,
    onOpenLightbox: (List<MediaDTO>, Int) -> Unit,
    onOpenCalendarDate: (String) -> Unit,
    modifier: Modifier = Modifier,
    onBottomInsetMeasured: (Float) -> Unit = {},
) {
    val state by uiStateFlow.collectAsStateWithLifecycle()
    val current = state ?: return
    val progressState = slideProgressFlow.collectAsStateWithLifecycle()
    val slideProgressProvider = remember(progressState) { { progressState.value } }
    TripPlaybackOverlayContent(
        state = current,
        isMapCanvasDark = isMapCanvasDark,
        supports3DFlyover = supports3DFlyover,
        actions = actions,
        onOpenLightbox = onOpenLightbox,
        onOpenCalendarDate = onOpenCalendarDate,
        modifier = modifier,
        slideProgressProvider = slideProgressProvider,
        onBottomInsetMeasured = onBottomInsetMeasured,
    )
}

/**
 * 纯参数无副作用的回放覆盖层渲染器（便于 Compose Preview 与独立插桩 UI 测试）：
 * - 自动按底图明暗切换对比度主题；
 * - 沉浸放映期保持屏幕常亮，退出后恢复；
 * - 系统返回键先退出沉浸放映、再退出回放；
 * - 应用退后台时自动暂停播放。
 */
@Composable
internal fun TripPlaybackOverlayContent(
    state: TripPlaybackUiState,
    isMapCanvasDark: Boolean,
    supports3DFlyover: Boolean,
    actions: PlaybackUiActions,
    onOpenLightbox: (List<MediaDTO>, Int) -> Unit,
    onOpenCalendarDate: (String) -> Unit,
    modifier: Modifier = Modifier,
    slideProgressProvider: () -> Float = { 0f },
    onBottomInsetMeasured: (Float) -> Unit = {},
) {
    val view = LocalView.current
    DisposableEffect(view, state.isPresentingStage) {
        val previous = view.keepScreenOn
        if (state.isPresentingStage) {
            view.keepScreenOn = true
        }
        onDispose {
            view.keepScreenOn = previous
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        actions.onPauseForBackground()
    }

    BackHandler(enabled = true) {
        if (state.isPresentingStage) {
            actions.onSetStagePresentation(false)
        } else {
            actions.onClose()
        }
    }

    val tripAccent = parseHexColor(state.tripColorHex, fallback = YearPaletteDefaultColor)

    OurTripsTheme(darkTheme = isMapCanvasDark) {
        AnimatedContent(
            targetState = state.isPresentingStage,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "playbackModeSwitch",
            modifier = modifier,
        ) { presentingStage ->
            if (presentingStage) {
                PlaybackStageOverlay(
                    state = state,
                    slideProgressProvider = slideProgressProvider,
                    tripAccent = tripAccent,
                    supports3DFlyover = supports3DFlyover,
                    actions = actions,
                    onOpenLightbox = onOpenLightbox,
                    onBottomInsetMeasured = onBottomInsetMeasured,
                )
            } else {
                PlaybackStandardOverlay(
                    state = state,
                    slideProgressProvider = slideProgressProvider,
                    tripAccent = tripAccent,
                    supports3DFlyover = supports3DFlyover,
                    actions = actions,
                    onOpenLightbox = onOpenLightbox,
                    onOpenCalendarDate = onOpenCalendarDate,
                    onBottomInsetMeasured = onBottomInsetMeasured,
                )
            }
        }
    }
}
