@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package cn.yokumi.ourtrips.feature.root

import cn.yokumi.ourtrips.core.media.MediaCacheSeeder
import cn.yokumi.ourtrips.core.media.PhotoUploadPreparer
import cn.yokumi.ourtrips.core.media.PreparedPhoto
import cn.yokumi.ourtrips.core.model.AuthMeResponse
import cn.yokumi.ourtrips.core.model.PatchField
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.UpdateSpaceRequest
import cn.yokumi.ourtrips.core.network.ApiError
import cn.yokumi.ourtrips.core.testing.Fixtures
import cn.yokumi.ourtrips.core.testing.StateTestHarness
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppShellViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun saveMomentPersistsCreatedPlaceSoRetryDoesNotDuplicatePlace() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val harness = StateTestHarness(this, tempFolder.newFolder(), dispatcher)
                val space = Fixtures.space("me", "个人空间")
                harness.sessionStore.saveToken("tok_1", Fixtures.origin)
                harness.api.onMe = { AuthMeResponse(user = Fixtures.user(), spaces = listOf(space)) }
                harness.sessionManager.boot()
                advanceUntilIdle()

                var createPlaceCalls = 0
                var createMomentCalls = 0
                harness.api.onCreatePlace = { slug, payload ->
                    createPlaceCalls += 1
                    Fixtures.snapshot(slug).places.firstOrNull() ?: PlaceDTO(
                        id = "plc_created_$createPlaceCalls",
                        spaceId = "spc_me",
                        name = payload.name,
                        latitude = payload.latitude,
                        longitude = payload.longitude,
                        kind = payload.kind,
                        province = payload.province,
                        city = payload.city,
                        district = payload.district,
                        note = payload.note,
                        createdBy = Fixtures.userId,
                        updatedAt = "2026-01-01T00:00:00.000Z",
                    )
                }
                harness.api.onCreateMoment = { _, payload ->
                    createMomentCalls += 1
                    if (createMomentCalls == 1) {
                        throw ApiError.Network("timeout")
                    }
                    assertEquals("plc_created_1", payload.placeId)
                    "mom_1"
                }

                val viewModel = createViewModel(harness, backgroundScope)
                viewModel.moments.openNew()
                viewModel.moments.updateDraft {
                    it.copy(
                        creatingPlace = true,
                        newPlaceName = "西湖断桥",
                        newPlaceLat = "30.2592",
                        newPlaceLng = "120.1514",
                        text = "晴日漫步",
                    )
                }

                // 第一次保存：建点成功，提交时刻失败
                viewModel.moments.save()
                advanceUntilIdle()

                val failedDraft = viewModel.moments.draft.value
                assertNotNull(failedDraft)
                assertFalse(failedDraft!!.creatingPlace)
                assertEquals("plc_created_1", failedDraft.placeId)
                assertEquals(1, createPlaceCalls)
                assertEquals(1, createMomentCalls)

                // 第二次重试保存：应复用已建地点，不再重复调用 createPlace
                viewModel.moments.save()
                advanceUntilIdle()

                assertNull(viewModel.moments.draft.value)
                assertEquals(1, createPlaceCalls)
                assertEquals(2, createMomentCalls)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun saveSpaceSettingsForwardsUnchangedMapboxToken() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val harness = StateTestHarness(this, tempFolder.newFolder(), dispatcher)
                val space = Fixtures.space("me", "个人空间")
                harness.sessionStore.saveToken("tok_1", Fixtures.origin)
                harness.api.onMe = { AuthMeResponse(user = Fixtures.user(), spaces = listOf(space)) }
                harness.sessionManager.boot()
                advanceUntilIdle()

                var captured: UpdateSpaceRequest? = null
                harness.api.onUpdateSpace = { _, payload ->
                    captured = payload
                    listOf(space.copy(name = payload.name ?: space.name))
                }

                val viewModel = createViewModel(harness, backgroundScope)
                viewModel.spaceSettings.open()
                viewModel.spaceSettings.saveGeneral(
                    name = "新空间名",
                    description = "简介",
                    mapboxToken = PatchField.Unchanged,
                )
                advanceUntilIdle()

                assertNotNull(captured)
                assertEquals("新空间名", captured!!.name)
                assertEquals(PatchField.Unchanged, captured!!.mapboxToken)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun deleteBillIgnoresConcurrentDuplicateCalls() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher) {
                val harness = StateTestHarness(this, tempFolder.newFolder(), dispatcher)
                val space = Fixtures.space("me", "个人空间")
                harness.sessionStore.saveToken("tok_1", Fixtures.origin)
                harness.api.onMe = { AuthMeResponse(user = Fixtures.user(), spaces = listOf(space)) }
                harness.sessionManager.boot()
                advanceUntilIdle()

                val gate = CompletableDeferred<Unit>()
                var deleteCalls = 0
                harness.api.onDeleteBill = { _, _ ->
                    deleteCalls += 1
                    gate.await()
                }

                val viewModel = createViewModel(harness, backgroundScope)
                viewModel.tripsAndBills.deleteBill("bill_1")
                viewModel.tripsAndBills.deleteBill("bill_1")
                advanceUntilIdle()

                assertEquals(1, deleteCalls)

                gate.complete(Unit)
                advanceUntilIdle()
                assertEquals(1, deleteCalls)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun cleanupOrphansDeletesUnboundMediaViaApplicationScope() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        val appScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            runTest(dispatcher) {
                val harness = StateTestHarness(this, tempFolder.newFolder(), dispatcher)
                val space = Fixtures.space("me", "个人空间")
                harness.sessionStore.saveToken("tok_1", Fixtures.origin)
                harness.api.onMe = { AuthMeResponse(user = Fixtures.user(), spaces = listOf(space)) }
                harness.sessionManager.boot()
                advanceUntilIdle()

                val deletedMediaIds = mutableListOf<String>()
                harness.api.onDeleteUnboundMedia = { _, mediaId -> deletedMediaIds += mediaId }

                val viewModel = createViewModel(harness, appScope)
                viewModel.moments.openNew()
                assertNotNull(viewModel.moments.draft.value)
                viewModel.moments.updateDraft { it.copy(newlyUploadedIds = setOf("med_orphan_1", "med_orphan_2")) }

                viewModel.moments.dismiss()
                advanceUntilIdle()

                assertEquals(setOf("med_orphan_1", "med_orphan_2"), deletedMediaIds.toSet())
            }
        } finally {
            appScope.cancel()
            Dispatchers.resetMain()
        }
    }

    private fun createViewModel(
        harness: StateTestHarness,
        appScope: CoroutineScope,
        photoPreparer: PhotoUploadPreparer = PhotoUploadPreparer {
            PreparedPhoto(
                mainBytes = byteArrayOf(1, 2, 3),
                thumbBytes = byteArrayOf(4, 5),
                width = 800,
                height = 600,
                takenAtIso = null,
                latitude = null,
                longitude = null,
            )
        },
        mediaCacheSeeder: MediaCacheSeeder = MediaCacheSeeder { _, _ -> },
    ): AppShellViewModel = AppShellViewModel(
        authRepository = harness.authRepository,
        spaceRepository = harness.spaceRepository,
        sessionManager = harness.sessionManager,
        activeSpaceStore = harness.activeSpaceStore,
        appMessages = harness.appMessages,
        photoPreparer = photoPreparer,
        mediaCacheSeeder = mediaCacheSeeder,
        applicationScope = appScope,
    )
}
