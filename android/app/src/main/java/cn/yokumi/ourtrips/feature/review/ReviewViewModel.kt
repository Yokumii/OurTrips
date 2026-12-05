@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package cn.yokumi.ourtrips.feature.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.yokumi.ourtrips.core.common.DefaultDispatcher
import cn.yokumi.ourtrips.core.geo.CityBoundary
import cn.yokumi.ourtrips.core.geo.CityRegionsStore
import cn.yokumi.ourtrips.core.state.ActiveSpaceStore
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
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
 * 回顾 Tab 的界面状态：观察 [ActiveSpaceStore.state] 与内置城市边界 [CityRegionsStore]，
 * 在快照、城市边界或选中年份变化时在后台线程重算年度/人生回顾数据；
 * 空间切换时外层 `MainRoute` 重建条目，本 ViewModel 随之重置。
 */
@HiltViewModel
class ReviewViewModel @Inject constructor(
    private val activeSpaceStore: ActiveSpaceStore,
    private val cityRegionsStore: CityRegionsStore,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val _selectedYear = MutableStateFlow<Int?>(null)
    val selectedYear: StateFlow<Int?> = _selectedYear.asStateFlow()

    private val _cities = MutableStateFlow<List<CityBoundary>>(emptyList())
    val cities: StateFlow<List<CityBoundary>> = _cities.asStateFlow()

    val reviewState: StateFlow<ReviewUiState?> = combine(
        activeSpaceStore.state.map { it.snapshot }.distinctUntilChanged(),
        _selectedYear,
        _cities,
    ) { snapshot, year, cities ->
        Triple(snapshot, year, cities)
    }.mapLatest { (snapshot, year, cities) ->
        if (snapshot == null) {
            null
        } else {
            withContext(defaultDispatcher) {
                val indexes = SnapshotIndexes(snapshot)
                if (year != null && year !in indexes.availableYears) {
                    _selectedYear.value = null
                }
                ReviewModel.compute(
                    snapshot = snapshot,
                    indexes = indexes,
                    cities = cities,
                    requestedYear = year,
                )
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null,
    )

    init {
        viewModelScope.launch {
            _cities.value = cityRegionsStore.cities()
        }
    }

    fun setYear(year: Int?) {
        _selectedYear.value = year
    }
}
