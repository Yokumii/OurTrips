@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package cn.yokumi.ourtrips.feature.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.common.DefaultDispatcher
import cn.yokumi.ourtrips.core.geo.CityBoundary
import cn.yokumi.ourtrips.core.geo.CityRegionsStore
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.state.ActiveSpaceStore
import cn.yokumi.ourtrips.core.state.AppMessages
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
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
 * 本 ViewModel 绑定于 `ReviewHomeRoute`，进入回顾 Tab 时按需创建，空间切换时随外层 `MainRoute` 重置。
 */
@HiltViewModel
class ReviewViewModel private constructor(
    private val activeSpaceStore: ActiveSpaceStore,
    private val cityRegionsStore: CityRegionsStore,
    private val appMessages: AppMessages,
    private val defaultDispatcher: CoroutineDispatcher,
    private val computeReview: (
        SpaceSnapshotDTO,
        SnapshotIndexes,
        List<CityBoundary>,
        Int?,
    ) -> ReviewUiState,
) : ViewModel() {

    @Inject
    constructor(
        activeSpaceStore: ActiveSpaceStore,
        cityRegionsStore: CityRegionsStore,
        appMessages: AppMessages,
        @DefaultDispatcher defaultDispatcher: CoroutineDispatcher,
    ) : this(
        activeSpaceStore = activeSpaceStore,
        cityRegionsStore = cityRegionsStore,
        appMessages = appMessages,
        defaultDispatcher = defaultDispatcher,
        computeReview = ReviewModel::compute,
    )

    private data class ComputeInput(
        val snapshot: SpaceSnapshotDTO,
        val indexes: SnapshotIndexes,
        val year: Int?,
        val cities: List<CityBoundary>,
    )

    private val requestedYear = MutableStateFlow<Int?>(null)

    private val _cities = MutableStateFlow<List<CityBoundary>>(emptyList())
    val cities: StateFlow<List<CityBoundary>> = _cities.asStateFlow()

    /** 仅在快照实例变化时在后台重建查找表，年份与城市更新直接复用。 */
    private val snapshotWithIndexes: Flow<Pair<SpaceSnapshotDTO, SnapshotIndexes>?> =
        activeSpaceStore.state
            .map { it.snapshot }
            .distinctUntilChanged()
            .mapLatest { snapshot ->
                snapshot?.let { current ->
                    withContext(defaultDispatcher) { current to SnapshotIndexes(current) }
                }
            }

    val reviewState: StateFlow<ReviewUiState?> = combine(
        snapshotWithIndexes,
        requestedYear,
        _cities,
    ) { snapshotPair, year, cities ->
        if (snapshotPair == null) {
            null
        } else {
            val (snapshot, indexes) = snapshotPair
            val effectiveYear = year?.takeIf { it in indexes.availableYears }
            ComputeInput(
                snapshot = snapshot,
                indexes = indexes,
                year = effectiveYear,
                cities = cities,
            )
        }
    }.distinctUntilChanged().mapLatest { input ->
        if (input == null) {
            null
        } else {
            withContext(defaultDispatcher) {
                computeReview(
                    input.snapshot,
                    input.indexes,
                    input.cities,
                    input.year,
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
        val availableYears = reviewState.value?.availableYears
        requestedYear.value = if (year != null && availableYears != null && year !in availableYears) {
            null
        } else {
            year
        }
    }

    fun showMessage(text: String) {
        appMessages.emit(AppMessage.Plain(text))
    }

    internal companion object {
        internal fun forTesting(
            activeSpaceStore: ActiveSpaceStore,
            cityRegionsStore: CityRegionsStore,
            defaultDispatcher: CoroutineDispatcher,
            appMessages: AppMessages = AppMessages(),
            computeReview: (
                SpaceSnapshotDTO,
                SnapshotIndexes,
                List<CityBoundary>,
                Int?,
            ) -> ReviewUiState = ReviewModel::compute,
        ): ReviewViewModel = ReviewViewModel(
            activeSpaceStore = activeSpaceStore,
            cityRegionsStore = cityRegionsStore,
            appMessages = appMessages,
            defaultDispatcher = defaultDispatcher,
            computeReview = computeReview,
        )
    }
}
