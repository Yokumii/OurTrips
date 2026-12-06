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
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/** 在真实 Android DataStore 环境下验证地图偏好设置的持久化、跨实例读取与恢复默认。 */
@RunWith(AndroidJUnit4::class)
class DataStoreMapSettingsStoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Test
    fun updatesPersistAcrossStoreInstancesAndResetRestoresDefault() = runBlocking {
        val file = File(context.cacheDir, "map-settings-test.preferences_pb")
        file.delete()
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { file }

        val writer = DataStoreMapSettingsStore(dataStore = dataStore, io = Dispatchers.IO)
        writer.ensureLoaded()
        assertEquals(MapSettings.Default, writer.settings.value)

        writer.update {
            it.copy(
                style = MapStyleOption.MONOCHROME,
                light = MapLightOption.DUSK,
                projection = MapProjectionOption.MERCATOR,
                showBuildings = false,
                autoTilt = false,
            )
        }
        writer.setShowRoutes(false)
        writer.setShowFog(false)

        val reader = DataStoreMapSettingsStore(dataStore = dataStore, io = Dispatchers.IO)
        reader.ensureLoaded()
        val restored = reader.settings.value

        assertEquals(MapStyleOption.MONOCHROME, restored.style)
        assertEquals(MapLightOption.DUSK, restored.light)
        assertEquals(MapProjectionOption.MERCATOR, restored.projection)
        assertFalse(restored.showBuildings)
        assertFalse(restored.autoTilt)
        assertFalse(restored.showRoutes)
        assertFalse(restored.showFog)

        reader.reset()
        assertEquals(MapSettings.Default, reader.settings.value)

        val afterReset = DataStoreMapSettingsStore(dataStore = dataStore, io = Dispatchers.IO)
        afterReset.ensureLoaded()
        assertEquals(MapSettings.Default, afterReset.settings.value)
    }
}
