@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package cn.yokumi.ourtrips.core.state

import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.model.AcceptInviteResponse
import cn.yokumi.ourtrips.core.model.AuthMeResponse
import cn.yokumi.ourtrips.core.model.AuthSessionResponse
import cn.yokumi.ourtrips.core.network.ApiError
import cn.yokumi.ourtrips.core.testing.Fixtures
import cn.yokumi.ourtrips.core.testing.stateHarness
import kotlinx.coroutines.CompletableDeferred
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

class SessionManagerTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    private val userId = Fixtures.userId
    private val origin = Fixtures.origin

    @Test
    fun `boot restores the session and reopens the space used last`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempDir.newFolder())
        harness.saveTokenLocally("t1")
        harness.api.onMe = {
            AuthMeResponse(
                user = Fixtures.user(),
                spaces = listOf(Fixtures.space("a"), Fixtures.space("b")),
                allowRegistration = false,
                hasGlobalMapboxToken = true,
            )
        }
        harness.lastSpaceStore.set(origin = origin, userId = userId, slug = "b")

        harness.sessionManager.boot()

        val session = harness.sessionManager.state.value
        assertFalse(session.isBooting)
        assertTrue(session.isAuthenticated)
        assertEquals(userId, session.user?.id)
        assertEquals(listOf("a", "b"), session.spaces.map { it.slug })
        assertFalse(session.allowRegistration)
        assertTrue(session.hasGlobalMapboxToken)
        assertEquals("t1", harness.api.token)
        assertEquals("b", harness.activeSpaceStore.state.value.slug)
        assertEquals("b", harness.activeSpaceStore.state.value.snapshot?.space?.slug)
    }

    @Test
    fun `boot falls back to the first space when the last one is unknown`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempDir.newFolder())
        harness.api.onMe = {
            AuthMeResponse(user = Fixtures.user(), spaces = listOf(Fixtures.space("a"), Fixtures.space("b")))
        }
        harness.lastSpaceStore.set(origin = origin, userId = userId, slug = "deleted-space")

        harness.sessionManager.boot()

        assertEquals("a", harness.activeSpaceStore.state.value.slug)
    }

    @Test
    fun `an expired local token is discarded`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempDir.newFolder())
        harness.saveTokenLocally("expired")

        harness.sessionManager.boot()

        val session = harness.sessionManager.state.value
        assertFalse(session.isBooting)
        assertNull(session.user)
        assertTrue(session.spaces.isEmpty())
        assertNull(harness.api.token)
        assertTrue(harness.sessionStore.tokens.isEmpty())
        assertEquals(ActiveSpaceState(), harness.activeSpaceStore.state.value)
    }

    @Test
    fun `a boot failure is reported and leaves the user signed out`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempDir.newFolder())

        harness.api.onMe = { throw ApiError.Network("offline") }
        harness.sessionManager.boot()

        val session = harness.sessionManager.state.value
        assertFalse(session.isBooting)
        assertNull(session.user)
        assertEquals(R.string.error_network, (session.bootError as AppMessage.Resource).id)
    }

    @Test
    fun `logging in saves the token and opens the first space`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempDir.newFolder())
        harness.api.onLogin = {
            AuthSessionResponse(user = Fixtures.user(), spaces = listOf(Fixtures.space("a")), token = "t2")
        }

        harness.sessionManager.login(email = "user@example.com", password = "pw")

        assertEquals("t2", harness.sessionStore.tokens[origin])
        assertEquals("t2", harness.api.token)
        assertTrue(harness.sessionManager.state.value.isAuthenticated)
        assertEquals("a", harness.activeSpaceStore.state.value.slug)
    }

    @Test
    fun `registering with an invite opens the space that was joined`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempDir.newFolder())
        harness.api.onRegister = {
            AuthSessionResponse(
                user = Fixtures.user(),
                spaces = listOf(Fixtures.space("personal"), Fixtures.space("team")),
                defaultSpaceSlug = "team",
                token = "t3",
            )
        }

        harness.sessionManager.register(
            email = "user@example.com",
            name = "U",
            password = "pw",
            inviteCode = "ABCD2345",
        )

        assertEquals("team", harness.activeSpaceStore.state.value.slug)
        assertEquals("t3", harness.sessionStore.tokens[origin])
    }

    @Test
    fun `a late unauthorized response logs out without calling the server`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempDir.newFolder())
        harness.api.onMe = {
            AuthMeResponse(user = Fixtures.user(), spaces = listOf(Fixtures.space("a")))
        }
        harness.sessionManager.boot()
        harness.snapshotCache.save(Fixtures.snapshot("a"), origin, userId, "a")
        harness.api.onSnapshot = { throw ApiError.Http(401, null) }

        harness.activeSpaceStore.refresh()

        assertFalse(harness.sessionManager.state.value.isAuthenticated)
        assertTrue(harness.sessionStore.tokens.isEmpty())
        assertNull(harness.api.token)
        assertFalse(harness.api.calls.contains("logout"))
        assertNull(harness.snapshotCache.load(origin, userId, "a"))
        assertEquals(ActiveSpaceState(), harness.activeSpaceStore.state.value)
        val toast = harness.messages.single() as AppMessage.Resource
        assertEquals(R.string.toast_session_expired, toast.id)
    }

    @Test
    fun `an unauthorized callback from the api client also logs out`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempDir.newFolder())
        harness.api.onMe = {
            AuthMeResponse(user = Fixtures.user(), spaces = listOf(Fixtures.space("a")))
        }
        harness.sessionManager.boot()

        harness.api.unauthorizedHandler!!.invoke()

        assertFalse(harness.sessionManager.state.value.isAuthenticated)
        assertFalse(harness.api.calls.contains("logout"))
    }

    @Test
    fun `logging out notifies the server and clears local data`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempDir.newFolder())
        harness.api.onMe = {
            AuthMeResponse(user = Fixtures.user(), spaces = listOf(Fixtures.space("a")))
        }
        harness.sessionManager.boot()

        harness.sessionManager.logout()

        assertTrue(harness.api.calls.contains("logout"))
        assertFalse(harness.sessionManager.state.value.isAuthenticated)
        assertTrue(harness.sessionStore.tokens.isEmpty())
        assertNull(harness.snapshotCache.load(origin, userId, "a"))
        assertEquals(ActiveSpaceState(), harness.activeSpaceStore.state.value)
    }

    @Test
    fun `an unauthorized response while signed out is ignored`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempDir.newFolder())

        harness.sessionManager.handleUnauthorizedSession()

        assertTrue(harness.messages.isEmpty())
        assertFalse(harness.api.calls.contains("logout"))
    }

    @Test
    fun `the space list follows the active space after a refresh or a lost permission`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = stateHarness(tempDir.newFolder())
            harness.api.onMe = {
                AuthMeResponse(user = Fixtures.user(), spaces = listOf(Fixtures.space("a", "旧名字")))
            }
            harness.sessionManager.boot()
            harness.api.onSnapshot = { slug -> Fixtures.snapshot(slug, "新名字") }

            harness.activeSpaceStore.refresh()
            assertEquals("新名字", harness.sessionManager.state.value.spaces.single().name)

            harness.api.onSnapshot = { slug ->
                if (slug == "a") throw ApiError.Http(403, null)
                Fixtures.snapshot(slug)
            }
            harness.api.onSpaces = { listOf(Fixtures.space("b")) }
            harness.activeSpaceStore.refresh()

            assertEquals(listOf("b"), harness.sessionManager.state.value.spaces.map { it.slug })
            assertEquals("b", harness.activeSpaceStore.state.value.slug)
        }

    @Test
    fun `accepting an invite switches to the joined space`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempDir.newFolder())
        harness.api.onMe = {
            AuthMeResponse(user = Fixtures.user(), spaces = listOf(Fixtures.space("a")))
        }
        harness.sessionManager.boot()
        harness.api.onAcceptInvite = {
            AcceptInviteResponse(
                spaceSlug = "team",
                spaces = listOf(Fixtures.space("personal"), Fixtures.space("team")),
            )
        }

        val joined = harness.sessionManager.acceptInvite("ABCD2345")

        assertEquals("team", joined)
        assertEquals(listOf("personal", "team"), harness.sessionManager.state.value.spaces.map { it.slug })
        assertEquals("team", harness.activeSpaceStore.state.value.slug)
    }

    @Test
    fun `cancelling the login caller after auth state flips still loads the initial space`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = stateHarness(tempDir.newFolder())
            val releaseSnapshot = CompletableDeferred<Unit>()
            harness.api.onLogin = {
                AuthSessionResponse(user = Fixtures.user(), spaces = listOf(Fixtures.space("a")), token = "t2")
            }
            harness.api.onSnapshot = { slug ->
                releaseSnapshot.await()
                Fixtures.snapshot(slug, "首空间")
            }

            val loginCallerJob = launch {
                harness.sessionManager.login(email = "user@example.com", password = "pw")
            }
            assertTrue(harness.sessionManager.state.value.isAuthenticated)
            assertNull(harness.activeSpaceStore.state.value.snapshot)

            // 模拟 AuthRoute 弹出后 AuthViewModel.viewModelScope 被取消。
            loginCallerJob.cancel()
            releaseSnapshot.complete(Unit)

            assertEquals("a", harness.activeSpaceStore.state.value.slug)
            assertEquals("首空间", harness.activeSpaceStore.state.value.snapshot?.space?.name)
            assertFalse(harness.activeSpaceStore.state.value.isRefreshing)
        }
}
