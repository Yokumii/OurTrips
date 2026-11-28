package cn.yokumi.ourtrips.feature.root

import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.common.AppMessage
import cn.yokumi.ourtrips.core.state.SessionState
import cn.yokumi.ourtrips.core.testing.Fixtures
import org.junit.Assert.assertEquals
import org.junit.Test

class RootPhaseTest {

    @Test
    fun `booting stays on the launch screen`() {
        assertEquals(RootPhase.Launch, rootPhaseFor(SessionState(isBooting = true), revision = 0))
    }

    @Test
    fun `an authenticated user lands on main at the current revision`() {
        val state = SessionState(
            isBooting = false,
            user = Fixtures.user(),
            spaces = listOf(Fixtures.space("trip-a")),
        )

        assertEquals(RootPhase.Main(7), rootPhaseFor(state, revision = 7))
    }

    @Test
    fun `a signed out user goes to auth`() {
        assertEquals(RootPhase.Auth, rootPhaseFor(SessionState(isBooting = false), revision = 5))
    }

    @Test
    fun `a boot failure also lands on auth where the error banner is shown`() {
        val state = SessionState(
            isBooting = false,
            bootError = AppMessage.Resource(R.string.error_network, "timeout"),
        )

        assertEquals(RootPhase.Auth, rootPhaseFor(state, revision = 3))
    }
}
