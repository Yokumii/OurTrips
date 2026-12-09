package cn.yokumi.ourtrips.core.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 在真实 Android DataStore 环境下验证逐站回放倍速与 3D 飞越偏好的持久化与跨实例读取。 */
@RunWith(AndroidJUnit4::class)
class DataStorePlaybackSettingsStoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Test
    fun speedAndFlyoverPersistAcrossStoreInstancesAndNormalizeInvalidValues() = runBlocking {
        val file = File(context.cacheDir, "playback-settings-test.preferences_pb")
        file.delete()
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { file }

        val writer = DataStorePlaybackSettingsStore(dataStore = dataStore, io = Dispatchers.IO)
        writer.ensureLoaded()
        assertEquals(PlaybackSettings.Default, writer.settings.value)

        writer.update { it.copy(speed = 1.5, isFlyover = true) }

        val reader = DataStorePlaybackSettingsStore(dataStore = dataStore, io = Dispatchers.IO)
        reader.ensureLoaded()
        assertEquals(1.5, reader.settings.value.speed, 1e-6)
        assertTrue(reader.settings.value.isFlyover)

        // 不支持的倍速自动规整回默认 1.0×
        reader.update { it.copy(speed = 9.0) }
        assertEquals(PlaybackSettings.DEFAULT_SPEED, reader.settings.value.speed, 1e-6)
    }
}
