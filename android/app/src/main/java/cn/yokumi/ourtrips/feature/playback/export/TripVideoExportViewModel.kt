package cn.yokumi.ourtrips.feature.playback.export

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.data.preferences.VideoExportSettingsStore
import cn.yokumi.ourtrips.core.geo.CityRegionsStore
import cn.yokumi.ourtrips.core.geo.FogOfWar
import cn.yokumi.ourtrips.core.media.VideoMediaStoreHelper
import cn.yokumi.ourtrips.core.media.VideoSaveOutcome
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 视频导出面板三阶段状态。 */
sealed interface TripVideoExportStage {
    data object Setup : TripVideoExportStage
    data class Rendering(val progress: TripVideoExportProgress) : TripVideoExportStage
    data class Completed(val result: TripVideoExportResult) : TripVideoExportStage
}

/** 视频导出面板完整界面状态。 */
data class TripVideoExportUiState(
    val config: TripVideoExportConfig = TripVideoExportConfig(),
    val stage: TripVideoExportStage = TripVideoExportStage.Setup,
    val errorMessage: String? = null,
    val isSavingToGallery: Boolean = false,
    val savedToGallery: Boolean = false,
    val copiedChapters: Boolean = false,
)

/**
 * 回放视频导出 ViewModel：
 * 托管三阶段状态、持久化偏好同步、协程导出生命周期、相册保存与临时文件清理。
 */
@HiltViewModel
class TripVideoExportViewModel @Inject constructor(
    private val settingsStore: VideoExportSettingsStore,
    private val coordinator: TripVideoExportCoordinator,
    private val cityRegionsStore: CityRegionsStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TripVideoExportUiState())
    val uiState: StateFlow<TripVideoExportUiState> = _uiState.asStateFlow()

    private var exportJob: Job? = null
    private var activeTempFile: File? = null

    init {
        refreshDefaults()
    }

    /** 每次打开面板时同步最新持久化偏好（含回放页共享的 `isFlyover` 开关）。 */
    fun refreshDefaults() {
        viewModelScope.launch {
            settingsStore.ensureLoaded()
            val persisted = settingsStore.settings.value
            _uiState.update { state ->
                if (state.stage is TripVideoExportStage.Setup) {
                    state.copy(
                        config = TripVideoExportConfig.fromSettings(
                            settings = persisted,
                            appearance = state.config.appearance,
                        ),
                    )
                } else {
                    state
                }
            }
        }
    }

    fun updateConfig(transform: (TripVideoExportConfig) -> TripVideoExportConfig) {
        val next = transform(_uiState.value.config)
        _uiState.update { it.copy(config = next, errorMessage = null) }
        viewModelScope.launch {
            settingsStore.update { next.toSettings() }
        }
    }

    fun startExport(
        trip: TripDTO,
        snapshot: SpaceSnapshotDTO,
        availableYears: List<Int>,
        mapSettings: MapSettings,
        systemDark: Boolean,
        isMapDark: Boolean,
        locale: Locale,
        emptyErrorText: String,
        failedErrorFormat: (String) -> String,
    ) {
        val config = _uiState.value.config
        exportJob?.cancel()
        deleteTempFile()

        _uiState.update {
            it.copy(
                stage = TripVideoExportStage.Rendering(
                    TripVideoExportProgress(
                        phase = TripVideoExportPhase.PreparingMedia(loaded = 0, total = 0),
                        fraction = 0.02,
                    ),
                ),
                errorMessage = null,
                savedToGallery = false,
                copiedChapters = false,
            )
        }

        exportJob = viewModelScope.launch {
            settingsStore.update { config.toSettings() }
            try {
                val fogWeights = computeFogWeights(snapshot)
                val result = coordinator.export(
                    request = TripVideoExportRequest(
                        trip = trip,
                        snapshot = snapshot,
                        availableYears = availableYears,
                        fogWeights = fogWeights,
                        mapSettings = mapSettings,
                        systemDark = systemDark,
                        isMapDark = isMapDark,
                        config = config,
                        locale = locale,
                    ),
                    onProgress = { progress ->
                        _uiState.update { current ->
                            val existingStage = current.stage
                            if (existingStage is TripVideoExportStage.Rendering) {
                                val retainedPreview = progress.previewBitmap
                                    ?: existingStage.progress.previewBitmap
                                current.copy(
                                    stage = TripVideoExportStage.Rendering(
                                        progress.copy(previewBitmap = retainedPreview),
                                    ),
                                )
                            } else {
                                current
                            }
                        }
                    },
                )
                activeTempFile = result.outputFile
                _uiState.update {
                    it.copy(
                        stage = TripVideoExportStage.Completed(result),
                        errorMessage = null,
                    )
                }
            } catch (_: TripVideoExportException.Cancelled) {
                _uiState.update { it.copy(stage = TripVideoExportStage.Setup) }
            } catch (_: TripVideoExportException.EmptyTrip) {
                _uiState.update {
                    it.copy(
                        stage = TripVideoExportStage.Setup,
                        errorMessage = emptyErrorText,
                    )
                }
            } catch (e: TripVideoExportException) {
                _uiState.update {
                    it.copy(
                        stage = TripVideoExportStage.Setup,
                        errorMessage = failedErrorFormat(e.message.orEmpty()),
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        stage = TripVideoExportStage.Setup,
                        errorMessage = failedErrorFormat(t.message.orEmpty()),
                    )
                }
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        exportJob = null
        _uiState.update { it.copy(stage = TripVideoExportStage.Setup) }
    }

    fun reconfigure() {
        deleteTempFile()
        _uiState.update {
            it.copy(
                stage = TripVideoExportStage.Setup,
                errorMessage = null,
                savedToGallery = false,
                copiedChapters = false,
            )
        }
    }

    fun saveToGallery(
        context: Context,
        saveFailedFormat: (String) -> String,
        onRequiresSafPicker: (suggestedFileName: String) -> Unit,
        onSaved: () -> Unit,
    ) {
        val result = (_uiState.value.stage as? TripVideoExportStage.Completed)?.result ?: return
        if (_uiState.value.isSavingToGallery || _uiState.value.savedToGallery) return
        _uiState.update { it.copy(isSavingToGallery = true, errorMessage = null) }

        viewModelScope.launch {
            val displayName = "OurTrips_${result.tripTitle}_${System.currentTimeMillis()}"
            when (val outcome = VideoMediaStoreHelper.saveVideoToGallery(context, result.outputFile, displayName)) {
                is VideoSaveOutcome.Saved -> {
                    _uiState.update { it.copy(isSavingToGallery = false, savedToGallery = true) }
                    onSaved()
                }

                VideoSaveOutcome.RequiresSafPicker -> {
                    _uiState.update { it.copy(isSavingToGallery = false) }
                    onRequiresSafPicker("$displayName.mp4")
                }

                is VideoSaveOutcome.Failed -> {
                    _uiState.update {
                        it.copy(
                            isSavingToGallery = false,
                            errorMessage = saveFailedFormat(outcome.message),
                        )
                    }
                }
            }
        }
    }

    fun saveToSafUri(context: Context, uri: Uri, saveFailedFormat: (String) -> String, onSaved: () -> Unit) {
        val result = (_uiState.value.stage as? TripVideoExportStage.Completed)?.result ?: return
        _uiState.update { it.copy(isSavingToGallery = true, errorMessage = null) }
        viewModelScope.launch {
            val ok = VideoMediaStoreHelper.writeVideoToUri(context, result.outputFile, uri)
            if (ok) {
                _uiState.update { it.copy(isSavingToGallery = false, savedToGallery = true) }
                onSaved()
            } else {
                _uiState.update {
                    it.copy(
                        isSavingToGallery = false,
                        errorMessage = saveFailedFormat("SAF write failed"),
                    )
                }
            }
        }
    }

    fun shareVideo(context: Context, chooserTitle: String) {
        val result = (_uiState.value.stage as? TripVideoExportStage.Completed)?.result ?: return
        viewModelScope.launch {
            VideoMediaStoreHelper.shareVideo(
                context = context,
                sourceFile = result.outputFile,
                fileNamePrefix = result.tripTitle,
                chooserTitle = chooserTitle,
            )
        }
    }

    fun markChaptersCopied() {
        _uiState.update { it.copy(copiedChapters = true) }
    }

    fun cleanupAndReset() {
        exportJob?.cancel()
        exportJob = null
        deleteTempFile()
        _uiState.update {
            it.copy(
                stage = TripVideoExportStage.Setup,
                errorMessage = null,
                isSavingToGallery = false,
                savedToGallery = false,
                copiedChapters = false,
            )
        }
    }

    private suspend fun computeFogWeights(snapshot: SpaceSnapshotDTO): Map<String, Int> {
        val cities = cityRegionsStore.cities()
        if (cities.isEmpty()) return emptyMap()
        val countsByPlace = HashMap<String, Int>()
        for (moment in snapshot.moments) {
            val pid = moment.placeId ?: continue
            countsByPlace[pid] = (countsByPlace[pid] ?: 0) + 1
        }
        val weighted = snapshot.places.map { place ->
            (place.longitude to place.latitude) to (countsByPlace[place.id] ?: 0).coerceAtLeast(1)
        }
        return FogOfWar.computeFogOfWar(cities = cities, weightedCoordinates = weighted).weights
    }

    private fun deleteTempFile() {
        activeTempFile?.let { file ->
            runCatching { if (file.exists()) file.delete() }
        }
        activeTempFile = null
    }

    override fun onCleared() {
        exportJob?.cancel()
        deleteTempFile()
        super.onCleared()
    }
}
