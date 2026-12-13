package cn.yokumi.ourtrips.core.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import cn.yokumi.ourtrips.core.common.IoDispatcher
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 回放视频导出偏好的持久化接口（JVM 单测使用内存替身）。 */
interface VideoExportSettingsStore {
    val settings: StateFlow<VideoExportSettings>

    /** 把磁盘持久值加载进内存流（幂等，重新读取共享的 `flyover` 键以保持与回放页一致）。 */
    suspend fun ensureLoaded()

    /** 原子更新导出偏好并持久化。 */
    suspend fun update(transform: (VideoExportSettings) -> VideoExportSettings)
}

@Singleton
class DataStoreVideoExportSettingsStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : VideoExportSettingsStore {

    private val _settings = MutableStateFlow(VideoExportSettings.Default)
    override val settings: StateFlow<VideoExportSettings> = _settings.asStateFlow()

    private val loadMutex = Mutex()

    private val ratioKey = stringPreferencesKey("ourtrips.videoExport.ratio.v1")
    private val safeAreaKey = booleanPreferencesKey("ourtrips.videoExport.safeArea.v1")
    private val speedKey = doublePreferencesKey("ourtrips.videoExport.speed.v1")

    /** 与 [DataStorePlaybackSettingsStore] 共享同一键，使回放页开启 3D 飞越直接带入导出配置。 */
    private val flyoverKey = booleanPreferencesKey("ourtrips.playback.flyover.v1")

    override suspend fun ensureLoaded() {
        loadMutex.withLock {
            val prefs = withContext(io) { dataStore.data.first() }
            _settings.value = decodeSettings(prefs)
        }
    }

    override suspend fun update(transform: (VideoExportSettings) -> VideoExportSettings) {
        loadMutex.withLock {
            val edited = withContext(io) {
                dataStore.edit { prefs ->
                    val current = decodeSettings(prefs)
                    val next = transform(current)
                    prefs[ratioKey] = next.aspectRatio.storageValue
                    prefs[safeAreaKey] = next.respectsSafeArea
                    prefs[flyoverKey] = next.isFlyover
                    prefs[speedKey] = PlaybackSettings.normalizeSpeed(next.speed)
                }
            }
            _settings.value = decodeSettings(edited)
        }
    }

    private fun decodeSettings(prefs: Preferences): VideoExportSettings = VideoExportSettings(
        aspectRatio = VideoExportAspectRatio.fromStorageValue(prefs[ratioKey]),
        respectsSafeArea = prefs[safeAreaKey] ?: true,
        isFlyover = prefs[flyoverKey] ?: false,
        speed = PlaybackSettings.normalizeSpeed(prefs[speedKey]),
    )
}
