package cn.yokumi.ourtrips.feature.root

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.common.ApplicationScope
import cn.yokumi.ourtrips.core.common.IoDispatcher
import cn.yokumi.ourtrips.core.data.repository.AuthRepository
import cn.yokumi.ourtrips.core.data.repository.SpaceRepository
import cn.yokumi.ourtrips.core.deeplink.PendingInviteLink
import cn.yokumi.ourtrips.core.media.PhotoPreprocessor
import cn.yokumi.ourtrips.core.model.CreateBillRequest
import cn.yokumi.ourtrips.core.model.CreateMomentRequest
import cn.yokumi.ourtrips.core.model.CreatePlaceRequest
import cn.yokumi.ourtrips.core.model.CreateTripRequest
import cn.yokumi.ourtrips.core.model.InvitePreviewDTO
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.PatchField
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.TripDTO
import cn.yokumi.ourtrips.core.model.UpdateMomentRequest
import cn.yokumi.ourtrips.core.model.UpdateSpaceRequest
import cn.yokumi.ourtrips.core.model.UpdateTripRequest
import cn.yokumi.ourtrips.core.network.ApiError
import cn.yokumi.ourtrips.core.state.ActiveSpaceStore
import cn.yokumi.ourtrips.core.state.AppMessages
import cn.yokumi.ourtrips.core.state.SessionEvent
import cn.yokumi.ourtrips.core.state.SessionManager
import cn.yokumi.ourtrips.core.state.SessionState
import cn.yokumi.ourtrips.feature.editor.BillEditorUiState
import cn.yokumi.ourtrips.feature.editor.MomentDraftBuilder
import cn.yokumi.ourtrips.feature.editor.MomentDraftUiState
import cn.yokumi.ourtrips.feature.editor.SpaceSettingsTab
import cn.yokumi.ourtrips.feature.editor.SpaceSettingsUiState
import cn.yokumi.ourtrips.feature.editor.TripEditorUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "受邀加入"确认层的展示状态，对应 iOS InviteArrivalSheet 的加载/预览/错误三态。 */
data class InvitePreviewUiState(
    val isLoading: Boolean = true,
    val preview: InvitePreviewDTO? = null,
    val error: AppMessage? = null,
    val isAccepting: Boolean = false,
)

/** 全局照片灯箱展示状态。 */
data class LightboxUiState(val media: List<MediaDTO>, val initialIndex: Int = 0)

/** 主界面外壳的模态状态；编辑器等模态迁移后在此逐个加入。 */
data class ShellUiState(
    /** 非空时由 [ModalHost] 弹出"受邀加入"确认层。 */
    val invite: PendingInviteLink? = null,
    val invitePreview: InvitePreviewUiState = InvitePreviewUiState(),
    /** 非空时由 [ModalHost] 弹出全屏照片灯箱。 */
    val lightbox: LightboxUiState? = null,
    /** 非空时由 [ModalHost] 弹出"空间与设置"底部抽屉。 */
    val spaceSettings: SpaceSettingsUiState? = null,
    /** 非空时由 [ModalHost] 弹出"记一笔花销"底部抽屉。 */
    val billEditor: BillEditorUiState? = null,
    /** 非空且未挂起选点时由 [ModalHost] 弹出"记一笔"底部抽屉。 */
    val momentDraft: MomentDraftUiState? = null,
    /** 非空时由 [ModalHost] 弹出"创建/编辑旅程"底部抽屉。 */
    val tripEditor: TripEditorUiState? = null,
    /** 空空间导入演示旅程的全局加载态（供地图欢迎卡与设置抽屉共用）。 */
    val isSeedingDemo: Boolean = false,
    /** 一键同步当前空间旅程路线的加载态。 */
    val isSyncingRoutes: Boolean = false,
) {
    /** 正在地图上点击拾取新建地点坐标。 */
    val isPickingCoordinate: Boolean
        get() = momentDraft?.isSuspendedForMapPick == true
}

/**
 * 主界面外壳的状态与动作：全局模态（受邀加入确认层、照片灯箱、空间与设置、账单与记一笔编辑器）与它们背后的业务动作。
 * 深链邀请通过 [SessionManager.events] 到达；模态挂在主外壳上，离开主界面自动销毁。
 */
@HiltViewModel
class AppShellViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val spaceRepository: SpaceRepository,
    private val sessionManager: SessionManager,
    private val activeSpaceStore: ActiveSpaceStore,
    private val appMessages: AppMessages,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:ApplicationScope private val applicationScope: CoroutineScope,
) : ViewModel() {
    val sessionState: StateFlow<SessionState> = sessionManager.state

    private val _uiState = MutableStateFlow(ShellUiState())
    val uiState: StateFlow<ShellUiState> = _uiState.asStateFlow()

    private var previewJob: Job? = null
    private var invitesJob: Job? = null
    private var momentUploadJob: Job? = null
    private val inFlightOperations = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            sessionManager.events.collect { event ->
                when (event) {
                    is SessionEvent.InviteArrived -> showInvite(event.invite)
                }
            }
        }
    }

    /** 打开全屏照片灯箱。 */
    fun openLightbox(media: List<MediaDTO>, initialIndex: Int = 0) {
        if (media.isEmpty()) return
        val safeIndex = initialIndex.coerceIn(0, media.lastIndex)
        _uiState.update { it.copy(lightbox = LightboxUiState(media = media, initialIndex = safeIndex)) }
    }

    /** 关闭全屏照片灯箱。 */
    fun dismissLightbox() {
        _uiState.update { it.copy(lightbox = null) }
    }

    /** 打开空间与设置抽屉；若当前是组织空间管理员则同时拉取邀请码列表。 */
    fun openSpaceSettings(initialTab: SpaceSettingsTab = SpaceSettingsTab.GENERAL) {
        _uiState.update { current ->
            current.copy(
                spaceSettings = SpaceSettingsUiState(
                    selectedTab = initialTab,
                    isSeedingDemo = current.isSeedingDemo,
                ),
            )
        }
        val currentSpace = activeSpaceStore.state.value.snapshot?.space
        if (currentSpace != null && currentSpace.isOrganization && currentSpace.isAdmin) {
            fetchInvites(currentSpace.slug)
        }
    }

    /** 关闭空间与设置抽屉。 */
    fun dismissSpaceSettings() {
        invitesJob?.cancel()
        _uiState.update { it.copy(spaceSettings = null) }
    }

    /** 打开账单编辑器抽屉。 */
    fun openBillEditor(defaultTripId: String? = null, defaultDateKey: String? = null) {
        if (!activeSpaceStore.isActiveSpaceReady) return
        _uiState.update {
            it.copy(
                billEditor = BillEditorUiState(
                    defaultTripId = defaultTripId,
                    defaultDateKey = defaultDateKey,
                ),
            )
        }
    }

    /** 关闭账单编辑器抽屉。 */
    fun dismissBillEditor() {
        _uiState.update { it.copy(billEditor = null) }
    }

    /** 提交新建账单并刷新空间快照。 */
    fun saveBill(payload: CreateBillRequest) {
        val slug = activeSpaceStore.state.value.slug ?: return
        if (_uiState.value.billEditor?.isSaving == true) return
        viewModelScope.launch {
            _uiState.update { it.copy(billEditor = it.billEditor?.copy(isSaving = true, error = null)) }
            try {
                spaceRepository.createBill(slug = slug, payload = payload)
                activeSpaceStore.refresh()
                appMessages.emit(AppMessage.Resource(R.string.toast_bill_saved))
                dismissBillEditor()
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    dismissBillEditor()
                } else {
                    _uiState.update {
                        it.copy(billEditor = it.billEditor?.copy(isSaving = false, error = error.userMessage))
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        billEditor = it.billEditor?.copy(
                            isSaving = false,
                            error = AppMessage.Plain(error.message.orEmpty()),
                        ),
                    )
                }
            }
        }
    }

    /** 删除指定账单并刷新空间快照。 */
    fun deleteBill(billId: String) {
        val slug = activeSpaceStore.state.value.slug ?: return
        val opKey = "bill:$billId"
        if (!inFlightOperations.add(opKey)) return
        viewModelScope.launch {
            try {
                spaceRepository.deleteBill(slug = slug, billId = billId)
                activeSpaceStore.refresh()
                appMessages.emit(AppMessage.Resource(R.string.toast_bill_deleted))
            } catch (error: ApiError) {
                if (!error.isUnauthorized) {
                    appMessages.emit(error.userMessage)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                appMessages.emit(AppMessage.Plain(error.message.orEmpty()))
            } finally {
                inFlightOperations.remove(opKey)
            }
        }
    }

    /** 打开新建时刻（记一笔）抽屉。 */
    fun openNewMoment(defaultTripId: String? = null, defaultPlaceId: String? = null, defaultDateKey: String? = null) {
        if (!activeSpaceStore.isActiveSpaceReady) return
        cleanupMomentDraftOrphans()
        _uiState.update {
            it.copy(
                momentDraft = MomentDraftBuilder.fromContext(
                    defaultTripId = defaultTripId,
                    defaultPlaceId = defaultPlaceId,
                    defaultDateKey = defaultDateKey,
                ),
            )
        }
    }

    /** 打开编辑已有时刻抽屉。 */
    fun openEditMoment(moment: MomentDTO) {
        if (!activeSpaceStore.isActiveSpaceReady) return
        cleanupMomentDraftOrphans()
        _uiState.update {
            it.copy(momentDraft = MomentDraftBuilder.fromContext(editingMoment = moment))
        }
    }

    fun updateMomentDraft(transform: (MomentDraftUiState) -> MomentDraftUiState) {
        _uiState.update { current ->
            val draft = current.momentDraft ?: return@update current
            current.copy(momentDraft = transform(draft))
        }
    }

    /** 挂起编辑器抽屉，进入地图点击拾取坐标模式。 */
    fun startMapCoordinatePick() {
        updateMomentDraft { it.copy(creatingPlace = true, isSuspendedForMapPick = true, error = null) }
    }

    /** 地图拾取到经纬度后写回草稿并恢复编辑器抽屉。 */
    fun finishMapCoordinatePick(latitude: Double, longitude: Double) {
        updateMomentDraft {
            it.copy(
                creatingPlace = true,
                newPlaceLat = String.format(Locale.ROOT, "%.6f", latitude),
                newPlaceLng = String.format(Locale.ROOT, "%.6f", longitude),
                isSuspendedForMapPick = false,
                error = null,
            )
        }
    }

    /** 取消地图拾取坐标并恢复编辑器抽屉。 */
    fun cancelMapCoordinatePick() {
        updateMomentDraft { it.copy(isSuspendedForMapPick = false) }
    }

    /** 预处理并逐张上传所选照片；自动回填 EXIF 拍摄时间与 GPS（不覆盖用户手动修改）。 */
    fun uploadMomentPhotos(context: Context, uris: List<Uri>) {
        val slug = activeSpaceStore.state.value.slug ?: return
        val draft = _uiState.value.momentDraft ?: return
        if (uris.isEmpty() || draft.isSaving) return

        val targetDraftId = draft.draftId
        val appContext = context.applicationContext
        momentUploadJob?.cancel()
        momentUploadJob = viewModelScope.launch {
            val thisJob = currentCoroutineContext()[Job]
            updateMomentDraftIf(targetDraftId) { it.copy(isUploading = true, error = null) }
            var detectedTime = false
            var detectedGps = false

            try {
                for (uri in uris) {
                    val current = _uiState.value.momentDraft?.takeIf { it.draftId == targetDraftId } ?: break
                    try {
                        val prepared = withContext(ioDispatcher) {
                            PhotoPreprocessor.prepareFromUri(appContext, uri)
                        }

                        val latestBeforeExif = _uiState.value.momentDraft
                        if (latestBeforeExif?.draftId != targetDraftId) break

                        if (prepared.takenAtIso != null && !latestBeforeExif.isEditing &&
                            !latestBeforeExif.occurredAtModified && !detectedTime
                        ) {
                            val parsed = MomentDraftBuilder.parseOccurredAtDateTime(prepared.takenAtIso)
                            if (parsed != null) {
                                updateMomentDraftIf(targetDraftId) {
                                    it.copy(
                                        originalOccurredAtIso = prepared.takenAtIso,
                                        dateKey = parsed.first,
                                        hour = parsed.second,
                                        minute = parsed.third,
                                    )
                                }
                                detectedTime = true
                            }
                        }

                        if (prepared.latitude != null && prepared.longitude != null &&
                            latestBeforeExif.placeId.isEmpty() && latestBeforeExif.newPlaceLat.isEmpty() &&
                            !detectedGps
                        ) {
                            updateMomentDraftIf(targetDraftId) {
                                it.copy(
                                    creatingPlace = true,
                                    newPlaceLat = String.format(Locale.ROOT, "%.6f", prepared.latitude),
                                    newPlaceLng = String.format(Locale.ROOT, "%.6f", prepared.longitude),
                                )
                            }
                            detectedGps = true
                        }

                        val uploaded = spaceRepository.uploadMedia(
                            slug = slug,
                            mainJpeg = prepared.mainJpeg,
                            thumbJpeg = prepared.thumbJpeg,
                            width = prepared.width,
                            height = prepared.height,
                        )

                        // 上传完成时若草稿已被放弃或已切换为新草稿，通过应用级作用域清理孤立文件。
                        if (_uiState.value.momentDraft?.draftId != targetDraftId) {
                            applicationScope.launch {
                                spaceRepository.deleteUnboundMedia(slug = slug, mediaId = uploaded.id)
                            }
                            break
                        }

                        updateMomentDraftIf(targetDraftId) {
                            it.copy(
                                uploadedMedia = it.uploadedMedia + uploaded,
                                newlyUploadedIds = it.newlyUploadedIds + uploaded.id,
                                mediaModified = true,
                            )
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: ApiError) {
                        if (error.isUnauthorized) {
                            dismissMomentEditor()
                            break
                        } else {
                            updateMomentDraftIf(targetDraftId) { it.copy(error = error.userMessage) }
                        }
                    } catch (error: Exception) {
                        updateMomentDraftIf(targetDraftId) {
                            it.copy(
                                error = AppMessage.Resource(
                                    R.string.moment_editor_upload_failed,
                                    error.message.orEmpty(),
                                ),
                            )
                        }
                    }
                }
            } finally {
                val hint = when {
                    detectedTime && detectedGps -> AppMessage.Resource(R.string.moment_editor_exif_time_and_gps)
                    detectedTime -> AppMessage.Resource(R.string.moment_editor_exif_time_only)
                    detectedGps -> AppMessage.Resource(R.string.moment_editor_exif_gps_only)
                    else -> null
                }
                if (momentUploadJob === thisJob) {
                    updateMomentDraftIf(targetDraftId) { current ->
                        current.copy(isUploading = false, exifHint = hint ?: current.exifHint)
                    }
                    momentUploadJob = null
                }
            }
        }
    }

    /** 从草稿移除单张照片；若属于本次新上传的临时文件则同步清理后端。 */
    fun removeMomentMedia(media: MediaDTO) {
        val slug = activeSpaceStore.state.value.slug ?: return
        val draft = _uiState.value.momentDraft ?: return
        if (draft.isSaving) return
        val wasNewlyUploaded = media.id in draft.newlyUploadedIds
        updateMomentDraft {
            it.copy(
                uploadedMedia = it.uploadedMedia.filterNot { item -> item.id == media.id },
                newlyUploadedIds = it.newlyUploadedIds - media.id,
                mediaModified = true,
            )
        }
        if (wasNewlyUploaded) {
            applicationScope.launch { spaceRepository.deleteUnboundMedia(slug = slug, mediaId = media.id) }
        }
    }

    /** 提交新建或编辑时刻（如勾选新建地点则先创建地点再提交时刻）。 */
    fun saveMoment() {
        val slug = activeSpaceStore.state.value.slug ?: return
        val draft = _uiState.value.momentDraft ?: return
        if (draft.isSaving || draft.isUploading) return

        viewModelScope.launch {
            updateMomentDraft { it.copy(isSaving = true, error = null) }
            try {
                var finalPlaceId: String? = draft.placeId.ifEmpty { null }
                if (draft.creatingPlace) {
                    val trimmedName = draft.newPlaceName.trim()
                    val lat = draft.newPlaceLat.trim().toDoubleOrNull()
                    val lng = draft.newPlaceLng.trim().toDoubleOrNull()
                    if (trimmedName.isEmpty() || lat == null || lng == null ||
                        lat !in -90.0..90.0 || lng !in -180.0..180.0
                    ) {
                        updateMomentDraft {
                            it.copy(
                                isSaving = false,
                                error = AppMessage.Resource(R.string.moment_editor_invalid_place),
                            )
                        }
                        return@launch
                    }
                    val createdPlace = spaceRepository.createPlace(
                        slug = slug,
                        payload = CreatePlaceRequest(
                            name = trimmedName,
                            latitude = lat,
                            longitude = lng,
                            kind = draft.newPlaceKind,
                            note = draft.newPlaceNote.trim(),
                        ),
                    )
                    finalPlaceId = createdPlace.id
                    // 建点成功后立即固化到草稿，避免后续提交时刻失败重试时重复创建地点。
                    updateMomentDraftIf(draft.draftId) {
                        it.copy(creatingPlace = false, placeId = createdPlace.id)
                    }
                }

                val parsedCost = MomentDraftBuilder.buildCostInfo(draft)
                val existing = draft.editingMoment
                if (existing != null) {
                    val occurredAtPatch: PatchField<String> = if (draft.occurredAtModified) {
                        PatchField.Value(MomentDraftBuilder.resolveOccurredAtIso(draft))
                    } else {
                        PatchField.Unchanged
                    }
                    val costPatch = when {
                        parsedCost == existing.cost -> PatchField.Unchanged
                        parsedCost != null -> PatchField.Value(parsedCost)
                        else -> PatchField.Clear
                    }
                    spaceRepository.updateMoment(
                        slug = slug,
                        momentId = existing.id,
                        payload = UpdateMomentRequest(
                            tripId = draft.tripId.ifEmpty { null }?.let { PatchField.Value(it) } ?: PatchField.Clear,
                            placeId = finalPlaceId?.let { PatchField.Value(it) } ?: PatchField.Clear,
                            kind = PatchField.Value(draft.kind),
                            occurredAt = occurredAtPatch,
                            text = PatchField.Value(draft.text),
                            cost = costPatch,
                            mediaIds = if (draft.mediaModified) {
                                PatchField.Value(draft.uploadedMedia.map { it.id })
                            } else {
                                PatchField.Unchanged
                            },
                        ),
                    )
                } else {
                    spaceRepository.createMoment(
                        slug = slug,
                        payload = CreateMomentRequest(
                            tripId = draft.tripId.ifEmpty { null },
                            placeId = finalPlaceId,
                            kind = draft.kind,
                            occurredAt = MomentDraftBuilder.resolveOccurredAtIso(draft),
                            text = draft.text,
                            cost = parsedCost,
                            mediaIds = draft.uploadedMedia.map { it.id },
                        ),
                    )
                }

                _uiState.update { it.copy(momentDraft = null) }
                activeSpaceStore.refresh()
                appMessages.emit(
                    AppMessage.Resource(
                        if (existing != null) R.string.toast_moment_updated else R.string.toast_moment_saved,
                    ),
                )
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    _uiState.update { it.copy(momentDraft = null) }
                } else {
                    updateMomentDraft { it.copy(isSaving = false, error = error.userMessage) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateMomentDraft {
                    it.copy(isSaving = false, error = AppMessage.Plain(error.message.orEmpty()))
                }
            }
        }
    }

    /** 放弃草稿并关闭记一笔抽屉，同时清理本次新上传的未绑定照片。 */
    fun dismissMomentEditor() {
        cleanupMomentDraftOrphans()
        _uiState.update { it.copy(momentDraft = null) }
    }

    /** 删除指定时刻并刷新快照。 */
    fun deleteMoment(momentId: String) {
        val slug = activeSpaceStore.state.value.slug ?: return
        val opKey = "moment:$momentId"
        if (!inFlightOperations.add(opKey)) return
        viewModelScope.launch {
            try {
                spaceRepository.deleteMoment(slug = slug, momentId = momentId)
                activeSpaceStore.refresh()
                appMessages.emit(AppMessage.Resource(R.string.toast_moment_deleted))
            } catch (error: ApiError) {
                if (!error.isUnauthorized) appMessages.emit(error.userMessage)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                appMessages.emit(AppMessage.Plain(error.message.orEmpty()))
            } finally {
                inFlightOperations.remove(opKey)
            }
        }
    }

    /** 删除指定地点并刷新快照（关联时刻不会被删除，仅取消地点关联）。 */
    fun deletePlace(placeId: String) {
        val slug = activeSpaceStore.state.value.slug ?: return
        val opKey = "place:$placeId"
        if (!inFlightOperations.add(opKey)) return
        viewModelScope.launch {
            try {
                spaceRepository.deletePlace(slug = slug, placeId = placeId)
                activeSpaceStore.refresh()
                appMessages.emit(AppMessage.Resource(R.string.toast_place_deleted))
            } catch (error: ApiError) {
                if (!error.isUnauthorized) appMessages.emit(error.userMessage)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                appMessages.emit(AppMessage.Plain(error.message.orEmpty()))
            } finally {
                inFlightOperations.remove(opKey)
            }
        }
    }

    /** 打开新建或编辑旅程抽屉。 */
    fun openTripEditor(editingTrip: TripDTO? = null) {
        if (!activeSpaceStore.isActiveSpaceReady) return
        _uiState.update { it.copy(tripEditor = TripEditorUiState(editingTrip = editingTrip)) }
    }

    /** 关闭旅程编辑器抽屉。 */
    fun dismissTripEditor() {
        _uiState.update { it.copy(tripEditor = null) }
    }

    /** 提交新建旅程并刷新空间快照。 */
    fun createTrip(payload: CreateTripRequest) {
        val slug = activeSpaceStore.state.value.slug ?: return
        if (_uiState.value.tripEditor?.isSaving == true) return
        viewModelScope.launch {
            _uiState.update { it.copy(tripEditor = it.tripEditor?.copy(isSaving = true, error = null)) }
            try {
                spaceRepository.createTrip(slug = slug, payload = payload)
                activeSpaceStore.refresh()
                appMessages.emit(AppMessage.Resource(R.string.toast_trip_created))
                dismissTripEditor()
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    dismissTripEditor()
                } else {
                    _uiState.update {
                        it.copy(tripEditor = it.tripEditor?.copy(isSaving = false, error = error.userMessage))
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        tripEditor = it.tripEditor?.copy(
                            isSaving = false,
                            error = AppMessage.Plain(error.message.orEmpty()),
                        ),
                    )
                }
            }
        }
    }

    /** 提交更新旅程并刷新空间快照。 */
    fun updateTrip(tripId: String, payload: UpdateTripRequest) {
        val slug = activeSpaceStore.state.value.slug ?: return
        if (_uiState.value.tripEditor?.isSaving == true) return
        viewModelScope.launch {
            _uiState.update { it.copy(tripEditor = it.tripEditor?.copy(isSaving = true, error = null)) }
            try {
                spaceRepository.updateTrip(slug = slug, tripId = tripId, payload = payload)
                activeSpaceStore.refresh()
                appMessages.emit(AppMessage.Resource(R.string.toast_trip_updated))
                dismissTripEditor()
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    dismissTripEditor()
                } else {
                    _uiState.update {
                        it.copy(tripEditor = it.tripEditor?.copy(isSaving = false, error = error.userMessage))
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        tripEditor = it.tripEditor?.copy(
                            isSaving = false,
                            error = AppMessage.Plain(error.message.orEmpty()),
                        ),
                    )
                }
            }
        }
    }

    /** 删除指定旅程并刷新空间快照。 */
    fun deleteTrip(tripId: String) {
        val slug = activeSpaceStore.state.value.slug ?: return
        if (_uiState.value.tripEditor?.isSaving == true) return
        val opKey = "trip:$tripId"
        if (!inFlightOperations.add(opKey)) return
        viewModelScope.launch {
            _uiState.update { it.copy(tripEditor = it.tripEditor?.copy(isSaving = true, error = null)) }
            try {
                spaceRepository.deleteTrip(slug = slug, tripId = tripId)
                dismissTripEditor()
                activeSpaceStore.refresh()
                appMessages.emit(AppMessage.Resource(R.string.toast_trip_deleted))
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    dismissTripEditor()
                } else {
                    _uiState.update {
                        it.copy(tripEditor = it.tripEditor?.copy(isSaving = false, error = error.userMessage))
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        tripEditor = it.tripEditor?.copy(
                            isSaving = false,
                            error = AppMessage.Plain(error.message.orEmpty()),
                        ),
                    )
                }
            } finally {
                inFlightOperations.remove(opKey)
            }
        }
    }

    /** 同步当前空间缺失的真实路网轨迹并刷新快照。 */
    fun syncRoutes() {
        val slug = activeSpaceStore.state.value.slug ?: return
        if (_uiState.value.isSyncingRoutes) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingRoutes = true) }
            try {
                val res = spaceRepository.syncRoutes(slug)
                activeSpaceStore.refresh()
                appMessages.emit(
                    if (res.fetched > 0) {
                        AppMessage.Resource(R.string.toast_routes_synced, res.fetched)
                    } else {
                        AppMessage.Resource(R.string.toast_routes_up_to_date)
                    },
                )
            } catch (error: ApiError) {
                if (!error.isUnauthorized) appMessages.emit(error.userMessage)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                appMessages.emit(AppMessage.Plain(error.message.orEmpty()))
            } finally {
                _uiState.update { it.copy(isSyncingRoutes = false) }
            }
        }
    }

    override fun onCleared() {
        cleanupMomentDraftOrphans()
        super.onCleared()
    }

    private fun updateMomentDraftIf(draftId: Long, transform: (MomentDraftUiState) -> MomentDraftUiState) {
        _uiState.update { current ->
            val draft = current.momentDraft ?: return@update current
            if (draft.draftId != draftId) return@update current
            current.copy(momentDraft = transform(draft))
        }
    }

    private fun cleanupMomentDraftOrphans() {
        momentUploadJob?.cancel()
        momentUploadJob = null
        val slug = activeSpaceStore.state.value.slug ?: return
        val orphans = _uiState.value.momentDraft?.newlyUploadedIds.orEmpty().toList()
        if (orphans.isNotEmpty()) {
            applicationScope.launch {
                for (mediaId in orphans) {
                    spaceRepository.deleteUnboundMedia(slug = slug, mediaId = mediaId)
                }
            }
        }
    }

    fun selectSpaceSettingsTab(tab: SpaceSettingsTab) {
        updateSpaceSettings { it.copy(selectedTab = tab, error = null, feedback = null) }
    }

    fun showSpaceSettingsFeedback(message: AppMessage) {
        updateSpaceSettings { it.copy(feedback = message, error = null) }
    }

    /** 保存当前空间的名称、简介与自定义 Mapbox Token（仅在用户修改 Token 时提交变更）。 */
    fun saveSpaceSettings(name: String, description: String, mapboxToken: PatchField<String>) {
        val slug = activeSpaceStore.state.value.slug ?: return
        if (_uiState.value.spaceSettings?.isSavingGeneral == true) return
        val cleanedName = name.trim()
        if (cleanedName.isEmpty()) return
        val cleanedDesc = description.trim()

        viewModelScope.launch {
            updateSpaceSettings { it.copy(isSavingGeneral = true, error = null, feedback = null) }
            try {
                val updatedSpaces = spaceRepository.updateSpace(
                    slug = slug,
                    payload = UpdateSpaceRequest(
                        name = cleanedName,
                        description = cleanedDesc,
                        mapboxToken = mapboxToken,
                    ),
                )
                sessionManager.replaceSpaces(updatedSpaces)
                activeSpaceStore.refresh()
                updateSpaceSettings {
                    it.copy(
                        isSavingGeneral = false,
                        feedback = AppMessage.Resource(R.string.space_settings_saved),
                    )
                }
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    dismissSpaceSettings()
                } else {
                    updateSpaceSettings { it.copy(isSavingGeneral = false, error = error.userMessage) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateSpaceSettings {
                    it.copy(isSavingGeneral = false, error = AppMessage.Plain(error.message.orEmpty()))
                }
            }
        }
    }

    /** 生成新组织邀请码并置顶到列表。 */
    fun createInvite(role: String, maxUses: Int?, expiresInDays: Int?) {
        val slug = activeSpaceStore.state.value.slug ?: return
        if (_uiState.value.spaceSettings?.isCreatingInvite == true) return
        viewModelScope.launch {
            updateSpaceSettings { it.copy(isCreatingInvite = true, error = null, feedback = null) }
            try {
                val created = spaceRepository.createInvite(
                    slug = slug,
                    role = role,
                    maxUses = maxUses,
                    expiresInDays = expiresInDays,
                )
                updateSpaceSettings {
                    it.copy(
                        isCreatingInvite = false,
                        invites = listOf(created) + it.invites,
                        feedback = AppMessage.Resource(R.string.space_settings_invite_created, created.code),
                    )
                }
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    dismissSpaceSettings()
                } else {
                    updateSpaceSettings { it.copy(isCreatingInvite = false, error = error.userMessage) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateSpaceSettings {
                    it.copy(isCreatingInvite = false, error = AppMessage.Plain(error.message.orEmpty()))
                }
            }
        }
    }

    /** 撤销指定邀请码。 */
    fun revokeInvite(inviteId: String) {
        val slug = activeSpaceStore.state.value.slug ?: return
        val opKey = "invite:$inviteId"
        if (!inFlightOperations.add(opKey)) return
        viewModelScope.launch {
            updateSpaceSettings { it.copy(error = null, feedback = null) }
            try {
                spaceRepository.deleteInvite(slug = slug, inviteId = inviteId)
                updateSpaceSettings { it.copy(invites = it.invites.filterNot { inv -> inv.id == inviteId }) }
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    dismissSpaceSettings()
                } else {
                    updateSpaceSettings { it.copy(error = error.userMessage) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateSpaceSettings { it.copy(error = AppMessage.Plain(error.message.orEmpty())) }
            } finally {
                inFlightOperations.remove(opKey)
            }
        }
    }

    /** 移除组织空间中的指定成员并刷新快照。 */
    fun removeMember(userId: String) {
        val slug = activeSpaceStore.state.value.slug ?: return
        val opKey = "member:$userId"
        if (!inFlightOperations.add(opKey)) return
        viewModelScope.launch {
            updateSpaceSettings { it.copy(error = null, feedback = null) }
            try {
                spaceRepository.removeMember(slug = slug, userId = userId)
                activeSpaceStore.refresh()
                updateSpaceSettings {
                    it.copy(feedback = AppMessage.Resource(R.string.space_settings_member_removed))
                }
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    dismissSpaceSettings()
                } else {
                    updateSpaceSettings { it.copy(error = error.userMessage) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateSpaceSettings { it.copy(error = AppMessage.Plain(error.message.orEmpty())) }
            } finally {
                inFlightOperations.remove(opKey)
            }
        }
    }

    /** 创建新的组织空间并切换过去。 */
    fun createOrganization(name: String, description: String) {
        if (_uiState.value.spaceSettings?.isCreatingOrg == true) return
        val cleanedName = name.trim()
        if (cleanedName.isEmpty()) return
        val cleanedDesc = description.trim()
        viewModelScope.launch {
            updateSpaceSettings { it.copy(isCreatingOrg = true, error = null, feedback = null) }
            try {
                val created = sessionManager.createOrganization(name = cleanedName, description = cleanedDesc)
                appMessages.emit(AppMessage.Resource(R.string.toast_created_org, created.name))
                dismissSpaceSettings()
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    dismissSpaceSettings()
                } else {
                    updateSpaceSettings { it.copy(isCreatingOrg = false, error = error.userMessage) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateSpaceSettings {
                    it.copy(isCreatingOrg = false, error = AppMessage.Plain(error.message.orEmpty()))
                }
            }
        }
    }

    /** 在空间设置内输入邀请码直接加入组织空间。 */
    fun joinOrganizationByCode(rawCode: String) {
        if (_uiState.value.spaceSettings?.isJoiningOrg == true) return
        val cleaned = rawCode.trim()
        if (cleaned.isEmpty()) return
        viewModelScope.launch {
            updateSpaceSettings { it.copy(isJoiningOrg = true, error = null, feedback = null) }
            try {
                sessionManager.acceptInvite(cleaned)
                appMessages.emit(AppMessage.Resource(R.string.toast_joined_org))
                dismissSpaceSettings()
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    dismissSpaceSettings()
                } else {
                    updateSpaceSettings { it.copy(isJoiningOrg = false, error = error.userMessage) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateSpaceSettings {
                    it.copy(isJoiningOrg = false, error = AppMessage.Plain(error.message.orEmpty()))
                }
            }
        }
    }

    /** 为当前空间导入演示旅程数据并刷新快照。 */
    fun seedDemo(dismissSettingsOnSuccess: Boolean = false) {
        val slug = activeSpaceStore.state.value.slug ?: return
        if (_uiState.value.isSeedingDemo) return
        viewModelScope.launch {
            _uiState.update { current ->
                current.copy(
                    isSeedingDemo = true,
                    spaceSettings = current.spaceSettings?.copy(
                        isSeedingDemo = true,
                        error = null,
                        feedback = null,
                    ),
                )
            }
            try {
                spaceRepository.seedDemo(slug)
                activeSpaceStore.refresh()
                appMessages.emit(AppMessage.Resource(R.string.toast_demo_seeded))
                _uiState.update { current ->
                    current.copy(
                        isSeedingDemo = false,
                        spaceSettings = if (dismissSettingsOnSuccess) {
                            null
                        } else {
                            current.spaceSettings?.copy(isSeedingDemo = false)
                        },
                    )
                }
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    _uiState.update { it.copy(isSeedingDemo = false, spaceSettings = null) }
                } else {
                    if (_uiState.value.spaceSettings != null) {
                        _uiState.update { current ->
                            current.copy(
                                isSeedingDemo = false,
                                spaceSettings = current.spaceSettings?.copy(
                                    isSeedingDemo = false,
                                    error = error.userMessage,
                                ),
                            )
                        }
                    } else {
                        _uiState.update { it.copy(isSeedingDemo = false) }
                        appMessages.emit(error.userMessage)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val msg = AppMessage.Plain(error.message.orEmpty())
                if (_uiState.value.spaceSettings != null) {
                    _uiState.update { current ->
                        current.copy(
                            isSeedingDemo = false,
                            spaceSettings = current.spaceSettings?.copy(isSeedingDemo = false, error = msg),
                        )
                    }
                } else {
                    _uiState.update { it.copy(isSeedingDemo = false) }
                    appMessages.emit(msg)
                }
            }
        }
    }

    private fun fetchInvites(slug: String) {
        invitesJob?.cancel()
        invitesJob = viewModelScope.launch {
            updateSpaceSettings { it.copy(isLoadingInvites = true) }
            try {
                val list = spaceRepository.listInvites(slug)
                updateSpaceSettings { it.copy(isLoadingInvites = false, invites = list) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                updateSpaceSettings { it.copy(isLoadingInvites = false) }
            }
        }
    }

    private fun updateSpaceSettings(transform: (SpaceSettingsUiState) -> SpaceSettingsUiState) {
        _uiState.update { current ->
            val settings = current.spaceSettings ?: return@update current
            current.copy(spaceSettings = transform(settings))
        }
    }

    /** 关闭邀请确认层。 */
    fun dismissInvite() {
        previewJob?.cancel()
        _uiState.update { it.copy(invite = null, invitePreview = InvitePreviewUiState()) }
    }

    /** 接受邀请并进入对应空间；失败时把错误留在确认层内展示。 */
    fun acceptInvite() {
        val invite = _uiState.value.invite ?: return
        val preview = _uiState.value.invitePreview.preview ?: return
        if (_uiState.value.invitePreview.isAccepting) return
        viewModelScope.launch {
            _uiState.update { it.copy(invitePreview = it.invitePreview.copy(isAccepting = true, error = null)) }
            try {
                sessionManager.acceptInvite(invite.code)
                appMessages.emit(AppMessage.Resource(R.string.toast_joined_space, preview.spaceName))
                dismissInvite()
            } catch (error: ApiError) {
                if (error.isUnauthorized) {
                    // 会话已由网络层失效回调处理；本层随之关闭。
                    dismissInvite()
                } else {
                    _uiState.update {
                        it.copy(invitePreview = it.invitePreview.copy(isAccepting = false, error = error.userMessage))
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        invitePreview = it.invitePreview.copy(
                            isAccepting = false,
                            error = AppMessage.Plain(error.message.orEmpty()),
                        ),
                    )
                }
            }
        }
    }

    /** 已经是该空间成员：直接切换过去。 */
    fun enterExistingSpace(space: SpaceDTO) {
        viewModelScope.launch {
            activeSpaceStore.selectSpace(space.slug)
            appMessages.emit(AppMessage.Resource(R.string.toast_switched_space, space.name))
            dismissInvite()
        }
    }

    private fun showInvite(invite: PendingInviteLink) {
        previewJob?.cancel()
        _uiState.update {
            it.copy(invite = invite, invitePreview = InvitePreviewUiState(isLoading = true))
        }
        previewJob = viewModelScope.launch {
            try {
                val preview = authRepository.previewInvite(invite.code)
                _uiState.update { it.copy(invitePreview = InvitePreviewUiState(isLoading = false, preview = preview)) }
            } catch (error: ApiError) {
                _uiState.update {
                    it.copy(invitePreview = InvitePreviewUiState(isLoading = false, error = error.userMessage))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        invitePreview = InvitePreviewUiState(
                            isLoading = false,
                            error = AppMessage.Plain(error.message.orEmpty()),
                        ),
                    )
                }
            }
        }
    }

    /** 预览指向的空间若已在本账号名下，则显示"直接进入"而不是"接受邀请"。 */
    fun existingSpaceFor(preview: InvitePreviewDTO): SpaceDTO? =
        sessionManager.state.value.spaces.firstOrNull { it.slug == preview.spaceSlug }
}
