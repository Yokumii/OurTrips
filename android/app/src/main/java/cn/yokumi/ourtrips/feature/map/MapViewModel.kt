@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package cn.yokumi.ourtrips.feature.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.common.DefaultDispatcher
import cn.yokumi.ourtrips.core.data.preferences.MapLightOption
import cn.yokumi.ourtrips.core.data.preferences.MapProjectionOption
import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.data.preferences.MapSettingsStore
import cn.yokumi.ourtrips.core.data.preferences.MapStyleOption
import cn.yokumi.ourtrips.core.geo.CityBoundary
import cn.yokumi.ourtrips.core.geo.CityRegionsStore
import cn.yokumi.ourtrips.core.geo.FogOfWar
import cn.yokumi.ourtrips.core.geo.FogOfWarResult
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.state.ActiveSpaceStore
import cn.yokumi.ourtrips.core.state.AppMessages
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 地图 Tab 的界面状态：年份过滤、雾效统计与全量地图显示设置。
 * 直接观察 [ActiveSpaceStore.state]，在快照、城市边界或选中年份变化时响应式重算雾效权重；
 * 空间切换时外层 [cn.yokumi.ourtrips.feature.root.MainRoute] 重建条目，本 ViewModel 随之重置。
 */
@HiltViewModel
class MapViewModel @Inject constructor(
    private val activeSpaceStore: ActiveSpaceStore,
    private val cityRegionsStore: CityRegionsStore,
    private val mapSettingsStore: MapSettingsStore,
    private val appMessages: AppMessages,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val _selectedYear = MutableStateFlow<Int?>(null)
    val selectedYear: StateFlow<Int?> = _selectedYear.asStateFlow()

    val settings: StateFlow<MapSettings> = mapSettingsStore.settings

    private val _cities = MutableStateFlow<List<CityBoundary>>(emptyList())
    val cities: StateFlow<List<CityBoundary>> = _cities.asStateFlow()

    val fogResult: StateFlow<FogOfWarResult?> = combine(
        activeSpaceStore.state.map { it.snapshot }.distinctUntilChanged(),
        _selectedYear,
        _cities,
    ) { snapshot, year, cities ->
        Triple(snapshot, year, cities)
    }.mapLatest { (snapshot, year, cities) ->
        if (snapshot == null || snapshot.places.isEmpty() || cities.isEmpty()) {
            null
        } else {
            withContext(defaultDispatcher) {
                computeFog(snapshot, cities, year)
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null,
    )

    init {
        viewModelScope.launch {
            mapSettingsStore.ensureLoaded()
            _cities.value = cityRegionsStore.cities()
        }
    }

    fun setYear(year: Int?) {
        _selectedYear.value = year
    }

    fun updateSettings(transform: (MapSettings) -> MapSettings) {
        viewModelScope.launch { mapSettingsStore.update(transform) }
    }

    fun resetSettings() {
        viewModelScope.launch { mapSettingsStore.reset() }
    }

    fun setStyle(style: MapStyleOption) = updateSettings { it.copy(style = style) }

    fun setLight(light: MapLightOption) = updateSettings { it.copy(light = light) }

    fun setShowBuildings(enabled: Boolean) = updateSettings { it.copy(showBuildings = enabled) }

    fun setShowRoads(enabled: Boolean) = updateSettings { it.copy(showRoads = enabled) }

    fun setShowPOIs(enabled: Boolean) = updateSettings { it.copy(showPOIs = enabled) }

    fun setShowTransit(enabled: Boolean) = updateSettings { it.copy(showTransit = enabled) }

    fun setShowLandmarks(enabled: Boolean) = updateSettings { it.copy(showLandmarks = enabled) }

    fun setAutoTilt(enabled: Boolean) = updateSettings { it.copy(autoTilt = enabled) }

    fun setProjection(projection: MapProjectionOption) = updateSettings { it.copy(projection = projection) }

    fun setShowRoutes(enabled: Boolean) = updateSettings { it.copy(showRoutes = enabled) }

    fun setShowFog(enabled: Boolean) = updateSettings { it.copy(showFog = enabled) }

    fun showMessage(text: String) {
        appMessages.emit(AppMessage.Plain(text))
    }

    private fun computeFog(
        snapshot: SpaceSnapshotDTO,
        cities: List<CityBoundary>,
        selectedYear: Int?,
    ): FogOfWarResult {
        // 与 iOS 一致：按选中年份过滤活动地点，权重为各地的时刻数（至少 1）。
        val momentCountsByPlace = HashMap<String, Int>()
        val activeIds = mutableSetOf<String>()
        for (moment in snapshot.moments) {
            if (selectedYear != null && moment.year != selectedYear) continue
            moment.placeId?.let { placeId ->
                momentCountsByPlace[placeId] = (momentCountsByPlace[placeId] ?: 0) + 1
                activeIds.add(placeId)
            }
        }
        if (selectedYear != null) {
            for (trip in snapshot.trips) {
                if (trip.coversYear(selectedYear)) activeIds.addAll(trip.placeIds)
            }
        }
        val weighted = snapshot.places
            .filter { selectedYear == null || it.id in activeIds }
            .map { place ->
                // FogOfWar 的坐标约定为 (经度, 纬度)。
                (place.longitude to place.latitude) to maxOf(1, momentCountsByPlace[place.id] ?: 0)
            }
        return FogOfWar.computeFogOfWar(cities, weighted)
    }
}
