package cn.yokumi.ourtrips.core.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

// 在设备上测试真实的 DataStore 实现：JVM 单元测试所在的 Windows 不允许 DataStore 重复写入同一个文件。
@RunWith(AndroidJUnit4::class)
class DataStoreLastSpaceStoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun newStore(name: String): DataStoreLastSpaceStore {
        val file = File(context.cacheDir, "$name.preferences_pb")
        file.delete()
        return DataStoreLastSpaceStore(PreferenceDataStoreFactory.create(scope = scope) { file })
    }

    @Test
    fun remembersTheLastSpacePerOriginAndUser() = runBlocking {
        val store = newStore("last-space-keys")
        assertNull(store.slug(origin = "https://a.example", userId = "u1"))

        store.set(origin = "https://a.example", userId = "u1", slug = "trip-a")
        store.set(origin = "https://a.example", userId = "u2", slug = "trip-b")
        store.set(origin = "https://b.example", userId = "u1", slug = "trip-c")

        assertEquals("trip-a", store.slug(origin = "https://a.example", userId = "u1"))
        assertEquals("trip-b", store.slug(origin = "https://a.example", userId = "u2"))
        assertEquals("trip-c", store.slug(origin = "https://b.example", userId = "u1"))
        assertNull(store.slug(origin = "https://b.example", userId = "u2"))
    }

    @Test
    fun settingAgainReplacesTheRememberedSpace() = runBlocking {
        val store = newStore("last-space-replace")

        store.set(origin = "https://a.example", userId = "u1", slug = "first")
        store.set(origin = "https://a.example", userId = "u1", slug = "second")

        assertEquals("second", store.slug(origin = "https://a.example", userId = "u1"))
    }

    @Test
    fun outlivesTheInstanceThatWroteIt() = runBlocking {
        val file = File(context.cacheDir, "last-space-persist.preferences_pb")
        file.delete()
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { file }
        DataStoreLastSpaceStore(dataStore).set(origin = "https://a.example", userId = "u1", slug = "stored")

        val stored = DataStoreLastSpaceStore(dataStore).slug(origin = "https://a.example", userId = "u1")

        assertEquals("stored", stored)
    }
}
