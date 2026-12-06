package cn.yokumi.ourtrips.feature.editor

import android.net.Uri
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.data.repository.SpaceRepository
import cn.yokumi.ourtrips.core.media.MediaCacheSeeder
import cn.yokumi.ourtrips.core.media.PhotoUploadPreparer
import cn.yokumi.ourtrips.core.model.CreateMomentRequest
import cn.yokumi.ourtrips.core.model.CreatePlaceRequest
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.PatchField
import cn.yokumi.ourtrips.core.model.UpdateMomentRequest
import cn.yokumi.ourtrips.core.network.ApiError
import cn.yokumi.ourtrips.core.state.ActiveSpaceStore
import cn.yokumi.ourtrips.core.state.AppMessages
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 时刻与地点写操作领域控制器：
 * 独立持有高频变化的 [draft] 状态流（避免每次输入字符触发主外壳重组），
 * 负责多图预处理上传、EXIF 回填、地图拾取坐标、保存时刻、删除时刻/地点及孤立媒体清理。
 */
class MomentMutationController(
    private val scope: CoroutineScope,
    private val applicationScope: CoroutineScope,
    private val spaceRepository: SpaceRepository,
    private val activeSpaceStore: ActiveSpaceStore,
    private val appMessages: AppMessages,
    private val photoPreparer: PhotoUploadPreparer,
    private val mediaCacheSeeder: MediaCacheSeeder = MediaCacheSeeder { _, _ -> },
) {
    private val _draft = MutableStateFlow<MomentDraftUiState?>(null)
    val draft: StateFlow<MomentDraftUiState?> = _draft.asStateFlow()

    private var uploadJob: Job? = null
    private val guard = InFlightKeyGuard()

    /** 打开新建时刻（记一笔）抽屉。 */
    fun openNew(defaultTripId: String? = null, defaultPlaceId: String? = null, defaultDateKey: String? = null) {
        if (!activeSpaceStore.isActiveSpaceReady) return
        cleanupOrphans()
        _draft.value = MomentDraftBuilder.fromContext(
            defaultTripId = defaultTripId,
            defaultPlaceId = defaultPlaceId,
            defaultDateKey = defaultDateKey,
        )
    }

    /** 打开编辑已有时刻抽屉。 */
    fun openEdit(moment: MomentDTO) {
        if (!activeSpaceStore.isActiveSpaceReady) return
        cleanupOrphans()
        _draft.value = MomentDraftBuilder.fromContext(editingMoment = moment)
    }

    fun updateDraft(transform: (MomentDraftUiState) -> MomentDraftUiState) {
        _draft.update { current -> current?.let(transform) }
    }

    /** 挂起编辑器抽屉，进入地图点击拾取坐标模式。 */
    fun startMapCoordinatePick() {
        updateDraft { it.copy(creatingPlace = true, isSuspendedForMapPick = true, error = null) }
    }

    /** 地图拾取到经纬度后写回草稿并恢复编辑器抽屉。 */
    fun finishMapCoordinatePick(latitude: Double, longitude: Double) {
        updateDraft {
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
        updateDraft { it.copy(isSuspendedForMapPick = false) }
    }

    /** 预处理并逐张上传所选照片；自动回填 EXIF 拍摄时间与 GPS（不覆盖用户手动修改）。 */
    fun uploadPhotos(uris: List<Uri>) {
        val slug = activeSpaceStore.state.value.slug ?: return
        val currentDraft = _draft.value ?: return
        if (uris.isEmpty() || currentDraft.isSaving) return

        val targetDraftId = currentDraft.draftId
        uploadJob?.cancel()
        uploadJob = scope.launch {
            val thisJob = currentCoroutineContext()[Job]
            updateDraftIf(targetDraftId) { it.copy(isUploading = true, error = null) }
            var detectedTime = false
            var detectedGps = false

            try {
                for (uri in uris) {
                    if (_draft.value?.draftId != targetDraftId) break
                    try {
                        val prepared = photoPreparer.prepare(uri)

                        val latestBeforeExif = _draft.value
                        if (latestBeforeExif?.draftId != targetDraftId) break

                        if (prepared.takenAtIso != null && !latestBeforeExif.isEditing &&
                            !latestBeforeExif.occurredAtModified && !detectedTime
                        ) {
                            val parsed = MomentDraftBuilder.parseOccurredAtDateTime(prepared.takenAtIso)
                            if (parsed != null) {
                                updateDraftIf(targetDraftId) {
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
                            updateDraftIf(targetDraftId) {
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
                            mainBytes = prepared.mainBytes,
                            thumbBytes = prepared.thumbBytes,
                            width = prepared.width,
                            height = prepared.height,
                            mainMimeType = prepared.mainMimeType,
                            thumbMimeType = prepared.thumbMimeType,
                        )

                        // 上传完成时若草稿已被放弃或已切换为新草稿，通过应用级作用域清理孤立文件。
                        if (_draft.value?.draftId != targetDraftId) {
                            applicationScope.launch {
                                spaceRepository.deleteUnboundMedia(slug = slug, mediaId = uploaded.id)
                            }
                            break
                        }

                        // 将本地刚编码好的主图与缩略图直接预热进媒体缓存，编辑器预览与灯箱零重复下载。
                        runCatching { mediaCacheSeeder.seed(uploaded, prepared) }

                        updateDraftIf(targetDraftId) {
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
                            dismiss()
                            break
                        } else {
                            updateDraftIf(targetDraftId) { it.copy(error = error.userMessage) }
                        }
                    } catch (error: Exception) {
                        updateDraftIf(targetDraftId) {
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
                if (uploadJob === thisJob) {
                    updateDraftIf(targetDraftId) { current ->
                        current.copy(isUploading = false, exifHint = hint ?: current.exifHint)
                    }
                    uploadJob = null
                }
            }
        }
    }

    /** 从草稿移除单张照片；若属于本次新上传的临时文件则同步清理后端。 */
    fun removeMedia(media: MediaDTO) {
        val slug = activeSpaceStore.state.value.slug ?: return
        val currentDraft = _draft.value ?: return
        if (currentDraft.isSaving) return
        val wasNewlyUploaded = media.id in currentDraft.newlyUploadedIds
        updateDraft {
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
    fun save() {
        val slug = activeSpaceStore.state.value.slug ?: return
        val currentDraft = _draft.value ?: return
        if (currentDraft.isSaving || currentDraft.isUploading) return

        scope.launch {
            updateDraft { it.copy(isSaving = true, error = null) }
            runGuardedMutation(
                onUnauthorized = { _draft.value = null },
                onFailure = { msg -> updateDraft { it.copy(isSaving = false, error = msg) } },
            ) {
                var finalPlaceId: String? = currentDraft.placeId.ifEmpty { null }
                if (currentDraft.creatingPlace) {
                    val trimmedName = currentDraft.newPlaceName.trim()
                    val lat = currentDraft.newPlaceLat.trim().toDoubleOrNull()
                    val lng = currentDraft.newPlaceLng.trim().toDoubleOrNull()
                    if (trimmedName.isEmpty() || lat == null || lng == null ||
                        lat !in -90.0..90.0 || lng !in -180.0..180.0
                    ) {
                        updateDraft {
                            it.copy(
                                isSaving = false,
                                error = AppMessage.Resource(R.string.moment_editor_invalid_place),
                            )
                        }
                        return@runGuardedMutation
                    }
                    val createdPlace = spaceRepository.createPlace(
                        slug = slug,
                        payload = CreatePlaceRequest(
                            name = trimmedName,
                            latitude = lat,
                            longitude = lng,
                            kind = currentDraft.newPlaceKind,
                            note = currentDraft.newPlaceNote.trim(),
                        ),
                    )
                    finalPlaceId = createdPlace.id
                    // 建点成功后立即固化到草稿，避免后续提交时刻失败重试时重复创建地点。
                    updateDraftIf(currentDraft.draftId) {
                        it.copy(creatingPlace = false, placeId = createdPlace.id)
                    }
                }

                val parsedCost = MomentDraftBuilder.buildCostInfo(currentDraft)
                val existing = currentDraft.editingMoment
                if (existing != null) {
                    val occurredAtPatch: PatchField<String> = if (currentDraft.occurredAtModified) {
                        PatchField.Value(MomentDraftBuilder.resolveOccurredAtIso(currentDraft))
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
                            tripId = currentDraft.tripId.ifEmpty { null }?.let { PatchField.Value(it) }
                                ?: PatchField.Clear,
                            placeId = finalPlaceId?.let { PatchField.Value(it) } ?: PatchField.Clear,
                            kind = PatchField.Value(currentDraft.kind),
                            occurredAt = occurredAtPatch,
                            text = PatchField.Value(currentDraft.text),
                            cost = costPatch,
                            mediaIds = if (currentDraft.mediaModified) {
                                PatchField.Value(currentDraft.uploadedMedia.map { it.id })
                            } else {
                                PatchField.Unchanged
                            },
                        ),
                    )
                } else {
                    spaceRepository.createMoment(
                        slug = slug,
                        payload = CreateMomentRequest(
                            tripId = currentDraft.tripId.ifEmpty { null },
                            placeId = finalPlaceId,
                            kind = currentDraft.kind,
                            occurredAt = MomentDraftBuilder.resolveOccurredAtIso(currentDraft),
                            text = currentDraft.text,
                            cost = parsedCost,
                            mediaIds = currentDraft.uploadedMedia.map { it.id },
                        ),
                    )
                }

                _draft.value = null
                activeSpaceStore.refresh()
                appMessages.emit(
                    AppMessage.Resource(
                        if (existing != null) R.string.toast_moment_updated else R.string.toast_moment_saved,
                    ),
                )
            }
        }
    }

    /** 放弃草稿并关闭记一笔抽屉，同时清理本次新上传的未绑定照片。 */
    fun dismiss() {
        cleanupOrphans()
        _draft.value = null
    }

    /** 删除指定时刻并刷新快照。 */
    fun deleteMoment(momentId: String) {
        val slug = activeSpaceStore.state.value.slug ?: return
        val opKey = "moment:$momentId"
        if (!guard.tryAcquire(opKey)) return
        scope.launch {
            try {
                runGuardedMutation(onFailure = { msg -> appMessages.emit(msg) }) {
                    spaceRepository.deleteMoment(slug = slug, momentId = momentId)
                    activeSpaceStore.refresh()
                    appMessages.emit(AppMessage.Resource(R.string.toast_moment_deleted))
                }
            } finally {
                guard.release(opKey)
            }
        }
    }

    /** 删除指定地点并刷新快照（关联时刻不会被删除，仅取消地点关联）。 */
    fun deletePlace(placeId: String) {
        val slug = activeSpaceStore.state.value.slug ?: return
        val opKey = "place:$placeId"
        if (!guard.tryAcquire(opKey)) return
        scope.launch {
            try {
                runGuardedMutation(onFailure = { msg -> appMessages.emit(msg) }) {
                    spaceRepository.deletePlace(slug = slug, placeId = placeId)
                    activeSpaceStore.refresh()
                    appMessages.emit(AppMessage.Resource(R.string.toast_place_deleted))
                }
            } finally {
                guard.release(opKey)
            }
        }
    }

    /** 取消上传并通过应用级作用域清理未绑定孤立媒体（供 dismiss 与 ViewModel.onCleared 调用）。 */
    fun cleanupOrphans() {
        uploadJob?.cancel()
        uploadJob = null
        val slug = activeSpaceStore.state.value.slug ?: return
        val orphans = _draft.value?.newlyUploadedIds.orEmpty().toList()
        if (orphans.isNotEmpty()) {
            applicationScope.launch {
                for (mediaId in orphans) {
                    spaceRepository.deleteUnboundMedia(slug = slug, mediaId = mediaId)
                }
            }
        }
    }

    private fun updateDraftIf(draftId: Long, transform: (MomentDraftUiState) -> MomentDraftUiState) {
        _draft.update { current ->
            if (current == null || current.draftId != draftId) return@update current
            transform(current)
        }
    }
}
