package cn.yokumi.ourtrips.core.state

import cn.yokumi.ourtrips.core.model.AuthMeResponse
import cn.yokumi.ourtrips.core.model.CreateSpaceResponse
import cn.yokumi.ourtrips.core.testing.Fixtures
import cn.yokumi.ourtrips.core.testing.StateTestHarness
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SpaceMutationsStateTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun createOrganizationUpdatesSpacesAndActivatesNewSpace() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val harness = StateTestHarness(this, tempFolder.newFolder(), dispatcher)
        val personal = Fixtures.space("me", "个人空间")
        val org = Fixtures.space("org-family", "家庭团")
        harness.sessionStore.saveToken("tok_1", Fixtures.origin)
        harness.api.onMe = { AuthMeResponse(user = Fixtures.user(), spaces = listOf(personal)) }
        harness.api.onCreateSpace = { _, _ -> CreateSpaceResponse(space = org, spaces = listOf(personal, org)) }

        harness.sessionManager.boot()
        assertEquals("me", harness.activeSpaceStore.state.value.slug)

        val created = harness.sessionManager.createOrganization(name = "家庭团", description = "周末出游")

        assertEquals("org-family", created.slug)
        assertEquals(listOf("me", "org-family"), harness.sessionManager.state.value.spaces.map { it.slug })
        assertEquals("org-family", harness.activeSpaceStore.state.value.slug)
    }

    @Test
    fun replaceSpacesUpdatesSessionSpaceList() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val harness = StateTestHarness(this, tempFolder.newFolder(), dispatcher)
        val updated = Fixtures.space("me", "新名字")

        harness.sessionManager.replaceSpaces(listOf(updated))

        assertEquals(listOf("新名字"), harness.sessionManager.state.value.spaces.map { it.name })
    }
}
