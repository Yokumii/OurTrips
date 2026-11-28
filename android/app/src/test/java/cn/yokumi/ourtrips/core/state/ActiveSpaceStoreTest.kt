@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package cn.yokumi.ourtrips.core.state

import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.network.ApiError
import cn.yokumi.ourtrips.core.testing.Fixtures
import cn.yokumi.ourtrips.core.testing.stateHarness
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ActiveSpaceStoreTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    private val userId = Fixtures.userId
    private val origin = Fixtures.origin

    @Test
    fun `activating a space shows the cached snapshot first and then the fresh one`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = stateHarness(tempDir.newFolder())
            val store = harness.activeSpaceStore
            harness.snapshotCache.save(Fixtures.snapshot("a", "cached"), origin, userId, "a")
            harness.api.onSnapshot = { slug -> Fixtures.snapshot(slug, "fresh") }
            val shownNames = mutableListOf<String?>()
            backgroundScope.launch {
                store.state.map { it.snapshot?.space?.name }.distinctUntilChanged().collect { shownNames += it }
            }

            store.activateSpace(slug = "a", userId = userId)

            val state = store.state.value
            assertEquals(listOf(null, "cached", "fresh"), shownNames)
            assertEquals("a", state.slug)
            assertTrue(state.isActiveSpaceReady)
            assertNull(state.loadError)
            assertFalse(state.isRefreshing)
            assertEquals(1, store.sessionRevision.value)
            assertEquals("fresh", harness.snapshotCache.load(origin, userId, "a")?.space?.name)
            assertEquals("a", harness.lastSpaceSlug())
        }

    @Test
    fun `a late response for a previously selected space is dropped`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = stateHarness(tempDir.newFolder())
            val store = harness.activeSpaceStore
            val releaseFirst = CompletableDeferred<Unit>()
            harness.api.onSnapshot = { slug ->
                if (slug == "a") releaseFirst.await()
                Fixtures.snapshot(slug)
            }
            val firstActivation = launch { store.activateSpace(slug = "a", userId = userId) }

            store.activateSpace(slug = "b", userId = userId)
            releaseFirst.complete(Unit)
            firstActivation.join()

            assertEquals("b", store.state.value.slug)
            assertEquals("b", store.state.value.snapshot?.space?.slug)
            assertNull(harness.snapshotCache.load(origin, userId, "a"))
            assertEquals("b", harness.lastSpaceSlug())
            assertEquals(2, store.sessionRevision.value)
        }

    @Test
    fun `clearing the space invalidates a load that is still in flight`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = stateHarness(tempDir.newFolder())
            val store = harness.activeSpaceStore
            val release = CompletableDeferred<Unit>()
            harness.api.onSnapshot = { slug ->
                release.await()
                Fixtures.snapshot(slug)
            }
            val activation = launch { store.activateSpace(slug = "a", userId = userId) }

            store.clear()
            release.complete(Unit)
            activation.join()

            assertEquals(ActiveSpaceState(), store.state.value)
            assertEquals(2, store.sessionRevision.value)
            assertNull(harness.snapshotCache.load(origin, userId, "a"))
        }

    @Test
    fun `a failed first load reports an error and a toast`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempDir.newFolder())
        val store = harness.activeSpaceStore
        harness.api.onSnapshot = { throw ApiError.Network("offline") }

        store.activateSpace(slug = "a", userId = userId)

        val state = store.state.value
        assertEquals(R.string.error_network, (state.loadError as AppMessage.Resource).id)
        assertFalse(state.isActiveSpaceReady)
        assertFalse(state.isRefreshing)
        assertEquals(R.string.error_network, (harness.messages.single() as AppMessage.Resource).id)
    }

    @Test
    fun `a failed refresh keeps the cached snapshot and shows no error state`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = stateHarness(tempDir.newFolder())
            val store = harness.activeSpaceStore
            harness.snapshotCache.save(Fixtures.snapshot("a", "cached"), origin, userId, "a")
            harness.api.onSnapshot = { throw ApiError.Http(500, "服务器内部错误") }

            store.activateSpace(slug = "a", userId = userId)

            assertEquals("cached", store.state.value.snapshot?.space?.name)
            assertNull(store.state.value.loadError)
            assertEquals(AppMessage.Plain("服务器内部错误"), harness.messages.single())
        }

    @Test
    fun `losing access to the active space switches to another one and tells the session`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = stateHarness(tempDir.newFolder())
            val store = harness.activeSpaceStore
            harness.snapshotCache.save(Fixtures.snapshot("a"), origin, userId, "a")
            harness.api.onSnapshot = { slug ->
                if (slug == "a") throw ApiError.Http(403, null)
                Fixtures.snapshot(slug)
            }
            harness.api.onSpaces = { listOf(Fixtures.space("a"), Fixtures.space("b", "空间 B")) }

            store.activateSpace(slug = "a", userId = userId)

            assertEquals("b", store.state.value.slug)
            assertNull(harness.snapshotCache.load(origin, userId, "a"))
            val event = harness.events.filterIsInstance<ActiveSpaceEvent.SpacesReplaced>().single()
            assertEquals(listOf("a", "b"), event.spaces.map { it.slug })
            val toast = harness.messages.single() as AppMessage.Resource
            assertEquals(R.string.toast_lost_space_access, toast.id)
            assertEquals("空间 B", toast.args.single())
        }

    @Test
    fun `an unauthorized response is reported to the session instead of being shown as an error`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = stateHarness(tempDir.newFolder())
            val store = harness.activeSpaceStore
            harness.api.onSnapshot = { throw ApiError.Http(401, null) }

            store.activateSpace(slug = "a", userId = userId)

            assertEquals(listOf<ActiveSpaceEvent>(ActiveSpaceEvent.Unauthorized), harness.events)
            assertNull(store.state.value.loadError)
            assertTrue(harness.messages.isEmpty())
        }

    @Test
    fun `other http errors are shown as a toast and recorded as the load error`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = stateHarness(tempDir.newFolder())
            harness.api.onSnapshot = { throw ApiError.Http(404, null) }

            harness.activeSpaceStore.activateSpace(slug = "a", userId = userId)

            assertEquals(R.string.error_not_found, (harness.messages.single() as AppMessage.Resource).id)
            assertEquals(
                R.string.error_not_found,
                (harness.activeSpaceStore.state.value.loadError as AppMessage.Resource).id,
            )
        }

    @Test
    fun `selecting the current space only refreshes it and keeps the session revision`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = stateHarness(tempDir.newFolder())
            val store = harness.activeSpaceStore
            store.activateSpace(slug = "a", userId = userId)
            val revision = store.sessionRevision.value
            harness.api.onSnapshot = { slug -> Fixtures.snapshot(slug, "reloaded") }

            store.selectSpace("a")

            assertEquals(revision, store.sessionRevision.value)
            assertEquals("reloaded", store.state.value.snapshot?.space?.name)
        }

    @Test
    fun `lookups are built from the current snapshot`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempDir.newFolder())
        val store = harness.activeSpaceStore
        harness.api.onSnapshot = { slug ->
            Fixtures.snapshot(slug).copy(
                places = listOf(place("p1"), place("p2")),
                moments = listOf(moment("m1", "2025-05-01"), moment("m2", "2026-01-01")),
            )
        }

        store.activateSpace(slug = "a", userId = userId)

        assertEquals(setOf("p1", "p2"), store.placesById.keys)
        assertEquals(setOf("m1", "m2"), store.momentsById.keys)
        assertEquals(listOf(2026, 2025), store.availableYears)
        assertFalse(store.tripsById.isNotEmpty())

        store.clear()

        assertTrue(store.placesById.isEmpty())
        assertTrue(store.availableYears.isEmpty())
    }

    private fun place(id: String) = PlaceDTO(
        id = id,
        spaceId = "s",
        name = id,
        latitude = 30.0,
        longitude = 120.0,
        kind = "spot",
        province = "",
        city = "",
        district = "",
        note = "",
        station = null,
        createdBy = "u",
        updatedAt = "2026-01-01",
    )

    private fun moment(id: String, dateKey: String) = MomentDTO(
        id = id,
        spaceId = "s",
        authorId = "u",
        authorName = "U",
        authorAvatarColor = "#000000",
        kind = MomentKind.MOMENT,
        occurredAt = "${dateKey}T10:00:00+08:00",
        dateKey = dateKey,
        text = "",
        media = emptyList(),
        createdAt = "2026-01-01",
        updatedAt = "2026-01-01",
    )
}
