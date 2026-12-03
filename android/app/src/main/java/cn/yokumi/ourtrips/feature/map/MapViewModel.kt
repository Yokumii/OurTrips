package cn.yokumi.ourtrips.feature.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.data.preferences.MapSettingsStore
import cn.yokumi.ourtrips.core.geo.CityBoundary
import cn.yokumi.ourtrips.core.geo.CityRegionsStore
import cn.yokumi.ourtrips.core.geo.FogOfWar
import cn.yokumi.ourtrips.core.geo.FogOfWarResult
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 地图 Tab 的界面状态：年份过滤、雾效统计与显示设置。
 * 快照数据由界面层传入，雾权重在快照或选中年份变化时后台重算。
 */
@HiltViewModel
class MapViewModel @Inject constructor(
    private val cityRegionsStore: CityRegionsStore,
    private val mapSettingsStore: MapSettingsStore,
) : ViewModel() {

    private val _selectedYear = MutableStateFlow<Int?>(null)
    val selectedYear: StateFlow<Int?> = _selectedYear.asStateFlow()

    val settings: StateFlow<MapSettings> = mapSettingsStore.settings

    private val _fogResult = MutableStateFlow<FogOfWarResult?>(null)
    val fogResult: StateFlow<FogOfWarResult?> = _fogResult.asStateFlow()

    private val _cities = MutableStateFlow<List<CityBoundary>>(emptyList())
    val cities: StateFlow<List<CityBoundary>> = _cities.asStateFlow()

    init {
        viewModelScope.launch {
            mapSettingsStore.ensureLoaded()
            _cities.value = cityRegionsStore.cities()
        }
    }

    fun setYear(year: Int?) {
        _selectedYear.value = year
    }

    fun setShowRoutes(enabled: Boolean) {
        viewModelScope.launch { mapSettingsStore.setShowRoutes(enabled) }
    }

    fun setShowFog(enabled: Boolean) {
        viewModelScope.launch { mapSettingsStore.setShowFog(enabled) }
    }

    /** 按当前选中年份重算雾效统计。 */
    fun computeFog(
        places: List<PlaceDTO>,
        moments: List<MomentDTO>,
        trips: List<TripDTO>,
        selectedYear: Int?,
    ) {
        if (places.isEmpty()) {
            _fogResult.update { null }
            return
        }
        viewModelScope.launch {
            val cities = cityRegionsStore.cities()
            if (cities.isEmpty()) {
                _fogResult.update { null }
                return@launch
            }
            // 与 iOS 一致：按选中年份过滤活动地点，权重为各地的时刻数（至少 1）。
            val momentCountsByPlace = HashMap<String, Int>()
            val activeIds = mutableSetOf<String>()
            for (moment in moments) {
                if (selectedYear != null && moment.dateKey.take(4).toIntOrNull() != selectedYear) continue
                moment.placeId?.let { placeId ->
                    momentCountsByPlace[placeId] = (momentCountsByPlace[placeId] ?: 0) + 1
                    activeIds.add(placeId)
                }
            }
            if (selectedYear != null) {
                for (trip in trips) {
                    val sy = trip.startDate.take(4).toIntOrNull() ?: 0
                    val ey = trip.endDate.take(4).toIntOrNull() ?: 0
                    if (sy <= selectedYear && ey >= selectedYear) activeIds.addAll(trip.placeIds)
                }
            }
            val weighted = places
                .filter { selectedYear == null || it.id in activeIds }
                .map { place ->
                    // FogOfWar 的坐标约定为 (经度, 纬度)。
                    (place.longitude to place.latitude) to maxOf(1, momentCountsByPlace[place.id] ?: 0)
                }
            _fogResult.update { FogOfWar.computeFogOfWar(cities, weighted) }
        }
    }
}
