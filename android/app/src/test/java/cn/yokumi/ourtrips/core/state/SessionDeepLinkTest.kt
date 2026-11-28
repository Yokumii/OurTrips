@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package cn.yokumi.ourtrips.core.state

import cn.yokumi.ourtrips.core.model.AuthMeResponse
import cn.yokumi.ourtrips.core.deeplink.AppDeepLink
import cn.yokumi.ourtrips.core.deeplink.PendingInviteLink
import cn.yokumi.ourtrips.core.testing.Fixtures
import cn.yokumi.ourtrips.core.testing.stateHarness
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 深链在会话层的分发：boot 暂存、未登录邀请暂存、登录转交、空间切换与拒绝。 */
class SessionDeepLinkTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun inviteLink(code: String = "ABCD2345") = PendingInviteLink(code = code)

    @Test
    fun `an invite link during boot waits for boot to finish`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempFolder.newFolder())

        harness.sessionManager.handleDeepLink(AppDeepLink.Invite(inviteLink()))
        // 仍在 boot：既没有暂存为待登录邀请，也没有发出界面事件。
        assertNull(harness.sessionManager.pendingInvite.value)
        assertTrue(harness.sessionEvents.isEmpty())

        harness.api.onMe = { AuthMeResponse(user = Fixtures.user(), spaces = listOf(Fixtures.space("trip-a"))) }
        harness.sessionManager.boot()

        // boot 完成（已登录）：暂存的邀请转交界面事件。
        assertTrue(harness.sessionEvents.filterIsInstance<SessionEvent.InviteArrived>().isNotEmpty())
    }

    @Test
    fun `an invite link while signed out is stored until login`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempFolder.newFolder())
        harness.api.onMe = { AuthMeResponse() }
        harness.sessionManager.boot()

        harness.sessionManager.handleDeepLink(AppDeepLink.Invite(inviteLink()))

        assertEquals("ABCD2345", harness.sessionManager.pendingInvite.value?.code)
        assertTrue(harness.sessionEvents.isEmpty())

        harness.sessionManager.login("user@example.com", "secret")

        // 登录完成后转交界面事件并清空暂存。
        assertTrue(harness.sessionEvents.filterIsInstance<SessionEvent.InviteArrived>().isNotEmpty())
        assertNull(harness.sessionManager.pendingInvite.value)
    }

    @Test
    fun `an invite link while signed in goes straight to the ui event`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempFolder.newFolder())
        harness.api.onMe = { AuthMeResponse(user = Fixtures.user(), spaces = listOf(Fixtures.space("trip-a"))) }
        harness.sessionManager.boot()

        harness.sessionManager.handleDeepLink(AppDeepLink.Invite(inviteLink()))

        val arrived = harness.sessionEvents.filterIsInstance<SessionEvent.InviteArrived>()
        assertEquals(1, arrived.size)
        assertEquals("ABCD2345", arrived.single().invite.code)
    }

    @Test
    fun `a space link switches to that space when the user has access`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempFolder.newFolder())
        harness.api.onMe = { AuthMeResponse(user = Fixtures.user(), spaces = listOf(Fixtures.space("trip-a"))) }
        harness.sessionManager.boot()

        harness.sessionManager.handleDeepLink(AppDeepLink.Space(slug = "trip-a", tab = null))

        assertEquals("trip-a", harness.activeSpaceStore.state.value.slug)
        assertTrue(harness.messages.isEmpty())
    }

    @Test
    fun `a space link the account cannot access shows a toast instead`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempFolder.newFolder())
        harness.api.onMe = { AuthMeResponse(user = Fixtures.user(), spaces = listOf(Fixtures.space("trip-a"))) }
        harness.sessionManager.boot()
        val slugBefore = harness.activeSpaceStore.state.value.slug

        harness.sessionManager.handleDeepLink(AppDeepLink.Space(slug = "private-space", tab = null))

        assertEquals(slugBefore, harness.activeSpaceStore.state.value.slug)
        assertTrue(harness.messages.isNotEmpty())
    }

    @Test
    fun `a space link while signed out is ignored`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempFolder.newFolder())
        harness.api.onMe = { AuthMeResponse() }
        harness.sessionManager.boot()

        harness.sessionManager.handleDeepLink(AppDeepLink.Space(slug = "trip-a", tab = null))

        assertNull(harness.activeSpaceStore.state.value.slug)
        assertTrue(harness.messages.isEmpty())
    }

    @Test
    fun `logging out clears a stored pending invite`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempFolder.newFolder())
        harness.api.onMe = { AuthMeResponse() }
        harness.sessionManager.boot()

        harness.sessionManager.handleDeepLink(AppDeepLink.Invite(inviteLink()))
        harness.sessionManager.logout(skipServerRequest = true)

        assertNull(harness.sessionManager.pendingInvite.value)
    }

    @Test
    fun `a space link refreshes when it is already the active space`() = runTest(UnconfinedTestDispatcher()) {
        val harness = stateHarness(tempFolder.newFolder())
        harness.api.onMe = { AuthMeResponse(user = Fixtures.user(), spaces = listOf(Fixtures.space("trip-a"))) }
        harness.sessionManager.boot()
        val snapshotCallsBefore = harness.api.calls.count { it == "snapshot:trip-a" }

        harness.sessionManager.handleDeepLink(AppDeepLink.Space(slug = "trip-a", tab = null))

        assertTrue(harness.api.calls.count { it == "snapshot:trip-a" } > snapshotCallsBefore)
    }
}
