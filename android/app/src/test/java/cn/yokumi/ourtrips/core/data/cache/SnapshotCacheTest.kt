@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package cn.yokumi.ourtrips.core.data.cache

import cn.yokumi.ourtrips.core.network.OurTripsJson
import cn.yokumi.ourtrips.core.testing.Fixtures
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SnapshotCacheTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    private val json = OurTripsJson.default
    private val origin = Fixtures.origin
    private val userId = Fixtures.userId

    private fun TestScope.cache(): SnapshotCache {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        return SnapshotCache(tempDir.newFolder(), json, dispatcher)
    }

    @Test
    fun `a saved snapshot loads back unchanged`() = runTest(UnconfinedTestDispatcher()) {
        val cache = cache()
        val snapshot = Fixtures.snapshot("a", "杭州周末")

        cache.save(snapshot, origin, userId, "a")

        assertEquals(snapshot, cache.load(origin, userId, "a"))
    }

    @Test
    fun `snapshots are isolated by origin, user and space`() = runTest(UnconfinedTestDispatcher()) {
        val cache = cache()
        cache.save(Fixtures.snapshot("a"), origin, userId, "a")

        assertNull(cache.load(origin, userId, "b"))
        assertNull(cache.load(origin, "usr_other", "a"))
        assertNull(cache.load("https://other.example", userId, "a"))
    }

    @Test
    fun `removeSpace, clearUser and clearAll remove only what they should`() = runTest(UnconfinedTestDispatcher()) {
        val cache = cache()
        cache.save(Fixtures.snapshot("a"), origin, userId, "a")
        cache.save(Fixtures.snapshot("b"), origin, userId, "b")
        cache.save(Fixtures.snapshot("c"), origin, "usr_other", "c")

        cache.removeSpace(origin, userId, "a")
        assertNull(cache.load(origin, userId, "a"))
        assertEquals("b", cache.load(origin, userId, "b")?.space?.slug)

        cache.clearUser(origin, userId)
        assertNull(cache.load(origin, userId, "b"))
        assertEquals("c", cache.load(origin, "usr_other", "c")?.space?.slug)

        cache.clearAll()
        assertNull(cache.load(origin, "usr_other", "c"))
    }

    @Test
    fun `a corrupted cache file reads as missing instead of crashing`() = runTest(UnconfinedTestDispatcher()) {
        val directory = tempDir.newFolder()
        val cache = SnapshotCache(directory, json, UnconfinedTestDispatcher(testScheduler))
        cache.save(Fixtures.snapshot("a"), origin, userId, "a")
        directory.walkTopDown().single { it.isFile && it.name.endsWith(".json") }.writeText("{not json")

        assertNull(cache.load(origin, userId, "a"))
    }

    @Test
    fun `saving leaves no temporary files behind and overwrites older snapshots`() =
        runTest(UnconfinedTestDispatcher()) {
            val directory = tempDir.newFolder()
            val cache = SnapshotCache(directory, json, UnconfinedTestDispatcher(testScheduler))

            cache.save(Fixtures.snapshot("a", "old"), origin, userId, "a")
            cache.save(Fixtures.snapshot("a", "new"), origin, userId, "a")

            assertEquals("new", cache.load(origin, userId, "a")?.space?.name)
            val files = directory.walkTopDown().filter(File::isFile).map { it.name }.toList()
            assertEquals(1, files.size)
            assertTrue(files.single().endsWith(".json"))
            assertFalse(files.single().endsWith(".tmp"))
        }
}
