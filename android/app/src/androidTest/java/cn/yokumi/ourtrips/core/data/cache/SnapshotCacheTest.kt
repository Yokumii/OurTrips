package cn.yokumi.ourtrips.core.data.cache

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yokumi.ourtrips.core.network.OurTripsJson
import cn.yokumi.ourtrips.testing.UiSamples
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** 在真实 Android 文件系统上验证空间快照缓存的原子读写、多账号/多域名隔离、损坏容错与清理接口。 */
@RunWith(AndroidJUnit4::class)
class SnapshotCacheTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun newCache(folderName: String): Pair<File, SnapshotCache> {
        val dir = File(context.cacheDir, folderName)
        dir.deleteRecursively()
        return dir to SnapshotCache(baseDirectory = dir, json = OurTripsJson.default, io = Dispatchers.IO)
    }

    @Test
    fun savesAndIsolatesSnapshotsByOriginUserAndSpace() = runBlocking {
        val (_, cache) = newCache("snapshot-cache-isolation")
        val snapA = UiSamples.snapshot(slug = "space-a", spaceName = "空间 A", placeCount = 2, tripCount = 1)
        val snapB = UiSamples.snapshot(slug = "space-b", spaceName = "空间 B", placeCount = 3, tripCount = 2)

        cache.save(snapA, origin = "https://a.example", userId = "u1", spaceSlug = "space-a")
        cache.save(snapB, origin = "https://a.example", userId = "u2", spaceSlug = "space-a")

        val loadedA = cache.load(origin = "https://a.example", userId = "u1", spaceSlug = "space-a")
        val loadedB = cache.load(origin = "https://a.example", userId = "u2", spaceSlug = "space-a")
        val missing = cache.load(origin = "https://b.example", userId = "u1", spaceSlug = "space-a")

        assertNotNull(loadedA)
        assertEquals("空间 A", loadedA?.space?.name)
        assertEquals("空间 B", loadedB?.space?.name)
        assertNull(missing)
    }

    @Test
    fun corruptCacheFileReturnsNullInsteadOfThrowing() = runBlocking {
        val (dir, cache) = newCache("snapshot-cache-corrupt")
        val snap = UiSamples.snapshot(slug = "broken", spaceName = "损坏测试")
        cache.save(snap, origin = "https://a.example", userId = "u1", spaceSlug = "broken")

        val jsonFile = dir.walkTopDown().first { it.isFile && it.extension == "json" }
        jsonFile.writeText("{ invalid json")

        assertNull(cache.load(origin = "https://a.example", userId = "u1", spaceSlug = "broken"))
    }

    @Test
    fun removeSpaceClearUserAndClearAllDeleteTargetedEntries() = runBlocking {
        val (_, cache) = newCache("snapshot-cache-cleanup")
        val snap1 = UiSamples.snapshot(slug = "s1", spaceName = "一")
        val snap2 = UiSamples.snapshot(slug = "s2", spaceName = "二")
        val snap3 = UiSamples.snapshot(slug = "s3", spaceName = "三")

        cache.save(snap1, origin = "https://a.example", userId = "u1", spaceSlug = "s1")
        cache.save(snap2, origin = "https://a.example", userId = "u1", spaceSlug = "s2")
        cache.save(snap3, origin = "https://a.example", userId = "u2", spaceSlug = "s3")

        cache.removeSpace(origin = "https://a.example", userId = "u1", spaceSlug = "s1")
        assertNull(cache.load(origin = "https://a.example", userId = "u1", spaceSlug = "s1"))
        assertNotNull(cache.load(origin = "https://a.example", userId = "u1", spaceSlug = "s2"))

        cache.clearUser(origin = "https://a.example", userId = "u1")
        assertNull(cache.load(origin = "https://a.example", userId = "u1", spaceSlug = "s2"))
        assertNotNull(cache.load(origin = "https://a.example", userId = "u2", spaceSlug = "s3"))

        cache.clearAll()
        assertNull(cache.load(origin = "https://a.example", userId = "u2", spaceSlug = "s3"))
    }
}
