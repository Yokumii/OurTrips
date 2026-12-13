package cn.yokumi.ourtrips.core.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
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

/** 逐站回放偏好的持久化接口（JVM 单测使用内存替身）。 */
interface PlaybackSettingsStore {
    val settings: StateFlow<PlaybackSettings>

    /** 把磁盘持久值加载进内存流（幂等）。 */
    suspend fun ensureLoaded()

    /** 原子更新回放偏好并持久化。 */
    suspend fun update(transform: (PlaybackSettings) -> PlaybackSettings)
}

@Singleton
class DataStorePlaybackSettingsStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : PlaybackSettingsStore {

    private val _settings = MutableStateFlow(PlaybackSettings.Default)
    override val settings: StateFlow<PlaybackSettings> = _settings.asStateFlow()

    private val loadMutex = Mutex()

    @Volatile
    private var isLoaded = false
    private val speedKey = doublePreferencesKey("ourtrips.playback.speed.v1")
    private val flyoverKey = booleanPreferencesKey("ourtrips.playback.flyover.v1")

    override suspend fun ensureLoaded() {
        if (isLoaded) return
        loadMutex.withLock {
            if (isLoaded) return
            val prefs = withContext(io) { dataStore.data.first() }
            _settings.value = decodeSettings(prefs)
            isLoaded = true
        }
    }

    override suspend fun update(transform: (PlaybackSettings) -> PlaybackSettings) {
        loadMutex.withLock {
            val edited = withContext(io) {
                dataStore.edit { prefs ->
                    val current = decodeSettings(prefs)
                    val next = transform(current)
                    prefs[speedKey] = PlaybackSettings.normalizeSpeed(next.speed)
                    prefs[flyoverKey] = next.isFlyover
                }
            }
            _settings.value = decodeSettings(edited)
            isLoaded = true
        }
    }

    private fun decodeSettings(prefs: Preferences): PlaybackSettings = PlaybackSettings(
        speed = PlaybackSettings.normalizeSpeed(prefs[speedKey]),
        isFlyover = prefs[flyoverKey] ?: false,
    )
}
