package cn.yokumi.ourtrips.feature.playback

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.yokumi.ourtrips.core.common.IoDispatcher
import cn.yokumi.ourtrips.core.data.preferences.PlaybackSettingsStore
import cn.yokumi.ourtrips.core.media.MediaPreloader
import cn.yokumi.ourtrips.core.model.PlaybackMapOverlay
import cn.yokumi.ourtrips.core.state.ActiveSpaceStore
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * 逐站回放 ViewModel：托管 [TripPlaybackController]，并监听当前空间快照变动以在旅程被删除或切换空间时自动退出。
 */
@HiltViewModel
class TripPlaybackViewModel @Inject constructor(
    private val activeSpaceStore: ActiveSpaceStore,
    settingsStore: PlaybackSettingsStore,
    mediaPreloader: MediaPreloader,
    @IoDispatcher ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val controller = TripPlaybackController(
        scope = viewModelScope,
        settingsStore = settingsStore,
        mediaPreloader = mediaPreloader,
        preloadDispatcher = ioDispatcher,
    )

    val isActive: StateFlow<Boolean> = controller.isActive
    val uiState: StateFlow<TripPlaybackUiState?> = controller.uiState
    val slideProgress: StateFlow<Float> = controller.slideProgress
    val mapOverlay: StateFlow<PlaybackMapOverlay?> = controller.mapOverlay

    init {
        viewModelScope.launch {
            activeSpaceStore.state.collect { spaceState ->
                controller.onSnapshotUpdated(spaceState.snapshot)
            }
        }
    }

    /** 按 [tripId] 启动逐站回放，支持指定起始站点索引或特定时刻 ID。 */
    fun start(tripId: String, startIndex: Int = 0, startMomentId: String? = null): Boolean {
        val snapshot = activeSpaceStore.state.value.snapshot ?: return false
        val indexes = SnapshotIndexes(snapshot)
        val trip = indexes.tripsById[tripId] ?: return false
        return controller.load(
            trip = trip,
            snapshot = snapshot,
            availableYears = indexes.availableYears,
            startIndex = startIndex,
            startMomentId = startMomentId,
        )
    }

    fun stop() = controller.stop()

    fun togglePlayPause() = controller.togglePlayPause()

    fun replay() = controller.replay()

    fun nextSlide() = controller.nextSlide()

    fun previousSlide() = controller.previousSlide()

    fun stepDay(direction: Int) = controller.stepDay(direction)

    fun jumpToSlide(index: Int, play: Boolean? = null, animateArrival: Boolean = false) =
        controller.jumpToSlide(requested = index, play = play, animateArrival = animateArrival)

    fun selectPhoto(index: Int) = controller.selectPhoto(index)

    fun stepPhoto(direction: Int) = controller.stepPhoto(direction)

    fun cycleSpeed() = controller.cycleSpeed()

    fun toggleFlyover() = controller.toggleFlyover()

    fun setStagePresentation(presenting: Boolean) = controller.setStagePresentation(presenting)

    fun setCardCollapsed(collapsed: Boolean) = controller.setCardCollapsed(collapsed)

    fun pauseForLightbox() = controller.pauseForLightbox()

    fun resumeAfterLightboxIfNeeded() = controller.resumeAfterLightboxIfNeeded()

    fun pauseForBackground() = controller.pauseForBackground()

    override fun onCleared() {
        controller.stop()
        super.onCleared()
    }
}
