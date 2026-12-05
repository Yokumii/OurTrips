package cn.yokumi.ourtrips.core.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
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
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.withContext

/** 地图设置的持久化接口（单测使用测试源集中的内存替身）。 */
interface MapSettingsStore {
    val settings: StateFlow<MapSettings>

    /** 把磁盘里的持久值加载进内存流（幂等）。 */
    suspend fun ensureLoaded()

    /** 原子更新设置并持久化。 */
    suspend fun update(transform: (MapSettings) -> MapSettings)

    /** 恢复全部地图设置为默认值并持久化。 */
    suspend fun reset()

    suspend fun setShowRoutes(enabled: Boolean) = update { it.copy(showRoutes = enabled) }

    suspend fun setShowFog(enabled: Boolean) = update { it.copy(showFog = enabled) }
}

@Singleton
class DataStoreMapSettingsStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : MapSettingsStore {

    private val _settings = MutableStateFlow(MapSettings.Default)
    override val settings: StateFlow<MapSettings> = _settings.asStateFlow()

    // 首次访问时把磁盘里的值加载进内存流；后续写入同时更新内存与磁盘。
    private val loaded = MutableStateFlow(false)

    private val styleKey = stringPreferencesKey("ourtrips.map.style")
    private val lightKey = stringPreferencesKey("ourtrips.map.light")
    private val showBuildingsKey = booleanPreferencesKey("ourtrips.map.showBuildings")
    private val showRoadsKey = booleanPreferencesKey("ourtrips.map.showRoads")
    private val showPOIsKey = booleanPreferencesKey("ourtrips.map.showPOIs")
    private val showTransitKey = booleanPreferencesKey("ourtrips.map.showTransit")
    private val showLandmarksKey = booleanPreferencesKey("ourtrips.map.showLandmarks")
    private val autoTiltKey = booleanPreferencesKey("ourtrips.map.autoTilt")
    private val projectionKey = stringPreferencesKey("ourtrips.map.projection")
    private val showRoutesKey = booleanPreferencesKey("ourtrips.map.showRoutes")
    private val showFogKey = booleanPreferencesKey("ourtrips.map.showFog")

    override suspend fun ensureLoaded() {
        if (loaded.value) return
        val prefs = withContext(io) { dataStore.data.first() }
        _settings.value = MapSettings(
            style = MapStyleOption.fromStorageValue(prefs[styleKey]),
            light = MapLightOption.fromStorageValue(prefs[lightKey]),
            showBuildings = prefs[showBuildingsKey] ?: MapSettings.Default.showBuildings,
            showRoads = prefs[showRoadsKey] ?: MapSettings.Default.showRoads,
            showPOIs = prefs[showPOIsKey] ?: MapSettings.Default.showPOIs,
            showTransit = prefs[showTransitKey] ?: MapSettings.Default.showTransit,
            showLandmarks = prefs[showLandmarksKey] ?: MapSettings.Default.showLandmarks,
            autoTilt = prefs[autoTiltKey] ?: MapSettings.Default.autoTilt,
            projection = MapProjectionOption.fromStorageValue(prefs[projectionKey]),
            showRoutes = prefs[showRoutesKey] ?: MapSettings.Default.showRoutes,
            showFog = prefs[showFogKey] ?: MapSettings.Default.showFog,
        )
        loaded.value = true
    }

    override suspend fun update(transform: (MapSettings) -> MapSettings) {
        ensureLoaded()
        val updated = _settings.updateAndGet(transform)
        persist(updated)
    }

    override suspend fun reset() {
        ensureLoaded()
        _settings.value = MapSettings.Default
        persist(MapSettings.Default)
    }

    private suspend fun persist(value: MapSettings) {
        withContext(io) {
            dataStore.edit { prefs ->
                prefs[styleKey] = value.style.storageValue
                prefs[lightKey] = value.light.storageValue
                prefs[showBuildingsKey] = value.showBuildings
                prefs[showRoadsKey] = value.showRoads
                prefs[showPOIsKey] = value.showPOIs
                prefs[showTransitKey] = value.showTransit
                prefs[showLandmarksKey] = value.showLandmarks
                prefs[autoTiltKey] = value.autoTilt
                prefs[projectionKey] = value.projection.storageValue
                prefs[showRoutesKey] = value.showRoutes
                prefs[showFogKey] = value.showFog
            }
        }
    }
}
