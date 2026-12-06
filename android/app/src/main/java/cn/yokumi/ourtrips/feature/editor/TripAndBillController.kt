package cn.yokumi.ourtrips.feature.editor

import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.data.repository.SpaceRepository
import cn.yokumi.ourtrips.core.model.CreateBillRequest
import cn.yokumi.ourtrips.core.model.CreateTripRequest
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.model.UpdateTripRequest
import cn.yokumi.ourtrips.core.state.ActiveSpaceStore
import cn.yokumi.ourtrips.core.state.AppMessages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 旅程与账单写操作领域控制器：托管账单编辑器、旅程编辑器及路线轨迹同步。 */
class TripAndBillController(
    private val scope: CoroutineScope,
    private val spaceRepository: SpaceRepository,
    private val activeSpaceStore: ActiveSpaceStore,
    private val appMessages: AppMessages,
) {
    private val _billEditor = MutableStateFlow<BillEditorUiState?>(null)
    val billEditor: StateFlow<BillEditorUiState?> = _billEditor.asStateFlow()

    private val _tripEditor = MutableStateFlow<TripEditorUiState?>(null)
    val tripEditor: StateFlow<TripEditorUiState?> = _tripEditor.asStateFlow()

    private val _isSyncingRoutes = MutableStateFlow(false)
    val isSyncingRoutes: StateFlow<Boolean> = _isSyncingRoutes.asStateFlow()

    private val guard = InFlightKeyGuard()

    /** 打开账单编辑器抽屉。 */
    fun openBillEditor(defaultTripId: String? = null, defaultDateKey: String? = null) {
        if (!activeSpaceStore.isActiveSpaceReady) return
        _billEditor.value = BillEditorUiState(
            defaultTripId = defaultTripId,
            defaultDateKey = defaultDateKey,
        )
    }

    /** 关闭账单编辑器抽屉。 */
    fun dismissBillEditor() {
        _billEditor.value = null
    }

    /** 提交新建账单并刷新空间快照。 */
    fun saveBill(payload: CreateBillRequest) {
        val slug = activeSpaceStore.state.value.slug ?: return
        if (_billEditor.value?.isSaving == true) return
        scope.launch {
            _billEditor.update { it?.copy(isSaving = true, error = null) }
            runGuardedMutation(
                onUnauthorized = ::dismissBillEditor,
                onFailure = { msg -> _billEditor.update { it?.copy(isSaving = false, error = msg) } },
            ) {
                spaceRepository.createBill(slug = slug, payload = payload)
                activeSpaceStore.refresh()
                appMessages.emit(AppMessage.Resource(R.string.toast_bill_saved))
                dismissBillEditor()
            }
        }
    }

    /** 删除指定账单并刷新空间快照。 */
    fun deleteBill(billId: String) {
        val slug = activeSpaceStore.state.value.slug ?: return
        val opKey = "bill:$billId"
        if (!guard.tryAcquire(opKey)) return
        scope.launch {
            try {
                runGuardedMutation(onFailure = { msg -> appMessages.emit(msg) }) {
                    spaceRepository.deleteBill(slug = slug, billId = billId)
                    activeSpaceStore.refresh()
                    appMessages.emit(AppMessage.Resource(R.string.toast_bill_deleted))
                }
            } finally {
                guard.release(opKey)
            }
        }
    }

    /** 打开新建或编辑旅程抽屉。 */
    fun openTripEditor(editingTrip: TripDTO? = null) {
        if (!activeSpaceStore.isActiveSpaceReady) return
        _tripEditor.value = TripEditorUiState(editingTrip = editingTrip)
    }

    /** 关闭旅程编辑器抽屉。 */
    fun dismissTripEditor() {
        _tripEditor.value = null
    }

    /** 提交新建旅程并刷新空间快照。 */
    fun createTrip(payload: CreateTripRequest) {
        val slug = activeSpaceStore.state.value.slug ?: return
        if (_tripEditor.value?.isSaving == true) return
        scope.launch {
            _tripEditor.update { it?.copy(isSaving = true, error = null) }
            runGuardedMutation(
                onUnauthorized = ::dismissTripEditor,
                onFailure = { msg -> _tripEditor.update { it?.copy(isSaving = false, error = msg) } },
            ) {
                spaceRepository.createTrip(slug = slug, payload = payload)
                activeSpaceStore.refresh()
                appMessages.emit(AppMessage.Resource(R.string.toast_trip_created))
                dismissTripEditor()
            }
        }
    }

    /** 提交更新旅程并刷新空间快照。 */
    fun updateTrip(tripId: String, payload: UpdateTripRequest) {
        val slug = activeSpaceStore.state.value.slug ?: return
        if (_tripEditor.value?.isSaving == true) return
        scope.launch {
            _tripEditor.update { it?.copy(isSaving = true, error = null) }
            runGuardedMutation(
                onUnauthorized = ::dismissTripEditor,
                onFailure = { msg -> _tripEditor.update { it?.copy(isSaving = false, error = msg) } },
            ) {
                spaceRepository.updateTrip(slug = slug, tripId = tripId, payload = payload)
                activeSpaceStore.refresh()
                appMessages.emit(AppMessage.Resource(R.string.toast_trip_updated))
                dismissTripEditor()
            }
        }
    }

    /** 删除指定旅程并刷新空间快照。 */
    fun deleteTrip(tripId: String) {
        val slug = activeSpaceStore.state.value.slug ?: return
        if (_tripEditor.value?.isSaving == true) return
        val opKey = "trip:$tripId"
        if (!guard.tryAcquire(opKey)) return
        scope.launch {
            _tripEditor.update { it?.copy(isSaving = true, error = null) }
            try {
                runGuardedMutation(
                    onUnauthorized = ::dismissTripEditor,
                    onFailure = { msg -> _tripEditor.update { it?.copy(isSaving = false, error = msg) } },
                ) {
                    spaceRepository.deleteTrip(slug = slug, tripId = tripId)
                    dismissTripEditor()
                    activeSpaceStore.refresh()
                    appMessages.emit(AppMessage.Resource(R.string.toast_trip_deleted))
                }
            } finally {
                guard.release(opKey)
            }
        }
    }

    /** 同步当前空间缺失的真实路网轨迹并刷新快照。 */
    fun syncRoutes() {
        val slug = activeSpaceStore.state.value.slug ?: return
        if (_isSyncingRoutes.value) return
        scope.launch {
            _isSyncingRoutes.value = true
            try {
                runGuardedMutation(onFailure = { msg -> appMessages.emit(msg) }) {
                    val res = spaceRepository.syncRoutes(slug)
                    activeSpaceStore.refresh()
                    appMessages.emit(
                        if (res.fetched > 0) {
                            AppMessage.Resource(R.string.toast_routes_synced, res.fetched)
                        } else {
                            AppMessage.Resource(R.string.toast_routes_up_to_date)
                        },
                    )
                }
            } finally {
                _isSyncingRoutes.value = false
            }
        }
    }
}
