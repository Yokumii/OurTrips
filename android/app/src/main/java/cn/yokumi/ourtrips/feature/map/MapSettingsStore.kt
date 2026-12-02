package cn.yokumi.ourtrips.feature.map

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import cn.yokumi.ourtrips.core.common.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** 矢量地图引擎的显示设置；Mapbox 专属样式字段随 Mapbox 引擎迁移时再加入。 */
data class MapSettings(
    val showRoutes: Boolean = true,
    val showFog: Boolean = false,
)

/** 地图设置的持久化接口（单测用内存替身）。 */
interface MapSettingsStore {
    val settings: StateFlow<MapSettings>

    /** 把磁盘里的持久值加载进内存流（幂等）。 */
    suspend fun ensureLoaded()

    suspend fun setShowRoutes(enabled: Boolean)

    suspend fun setShowFog(enabled: Boolean)
}

/** 内存实现：预览与测试使用。 */
class InMemoryMapSettingsStore(initial: MapSettings = MapSettings()) : MapSettingsStore {
    private val _settings = MutableStateFlow(initial)
    override val settings: StateFlow<MapSettings> = _settings.asStateFlow()

    override suspend fun ensureLoaded() = Unit

    override suspend fun setShowRoutes(enabled: Boolean) {
        _settings.update { it.copy(showRoutes = enabled) }
    }

    override suspend fun setShowFog(enabled: Boolean) {
        _settings.update { it.copy(showFog = enabled) }
    }
}

@Singleton
class DataStoreMapSettingsStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : MapSettingsStore {

    private val _settings = MutableStateFlow(MapSettings())
    override val settings: StateFlow<MapSettings> = _settings.asStateFlow()

    // 首次访问时把磁盘里的值加载进内存流；后续写入同时更新内存与磁盘。
    private val loaded = MutableStateFlow(false)

    private val showRoutesKey = booleanPreferencesKey("ourtrips.map.showRoutes")
    private val showFogKey = booleanPreferencesKey("ourtrips.map.showFog")

    override suspend fun ensureLoaded() {
        if (loaded.value) return
        val prefs = withContext(io) { dataStore.data.first() }
        _settings.update {
            it.copy(
                showRoutes = prefs[showRoutesKey] ?: it.showRoutes,
                showFog = prefs[showFogKey] ?: it.showFog,
            )
        }
        loaded.value = true
    }

    override suspend fun setShowRoutes(enabled: Boolean) {
        ensureLoaded()
        _settings.update { it.copy(showRoutes = enabled) }
        withContext(io) { dataStore.edit { it[showRoutesKey] = enabled } }
    }

    override suspend fun setShowFog(enabled: Boolean) {
        ensureLoaded()
        _settings.update { it.copy(showFog = enabled) }
        withContext(io) { dataStore.edit { it[showFogKey] = enabled } }
    }
}
