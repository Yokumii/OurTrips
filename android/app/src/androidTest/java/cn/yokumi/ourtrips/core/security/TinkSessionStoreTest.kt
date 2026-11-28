package cn.yokumi.ourtrips.core.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

// 令牌存储依赖 Android Keystore，所以必须在设备上测试。
@RunWith(AndroidJUnit4::class)
class TinkSessionStoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val origin = "https://trips.yokumi.cn"
    private val otherOrigin = "https://other.example"

    private class TestStore(val store: TinkSessionStore, val dataStore: DataStore<Preferences>)

    private fun newStore(name: String): TestStore {
        val file = File(context.cacheDir, "$name.preferences_pb")
        file.delete()
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { file }
        return TestStore(TinkSessionStore(context, dataStore), dataStore)
    }

    @Test
    fun savesAndLoadsAToken() = runBlocking {
        val store = newStore("tink-round-trip")

        store.store.saveToken("secret-token", origin)

        assertEquals("secret-token", store.store.loadToken(origin))
    }

    @Test
    fun overwritesAnExistingToken() = runBlocking {
        val store = newStore("tink-overwrite")
        store.store.saveToken("old", origin)

        store.store.saveToken("new", origin)

        assertEquals("new", store.store.loadToken(origin))
    }

    @Test
    fun keepsTokensOfDifferentOriginsApart() = runBlocking {
        val store = newStore("tink-origins")
        store.store.saveToken("production-token", origin)
        store.store.saveToken("local-token", "http://10.0.2.2:5173")

        assertEquals("production-token", store.store.loadToken(origin))
        assertEquals("local-token", store.store.loadToken("http://10.0.2.2:5173"))
        assertNull(store.store.loadToken(otherOrigin))
    }

    @Test
    fun matchesOriginsCaseInsensitively() = runBlocking {
        val store = newStore("tink-case")
        store.store.saveToken("token", origin)

        assertEquals("token", store.store.loadToken("HTTPS://Trips.Yokumi.CN"))
    }

    @Test
    fun clearingRemovesOnlyTheTokenOfThatOrigin() = runBlocking {
        val store = newStore("tink-clear")
        store.store.saveToken("a", origin)
        store.store.saveToken("b", otherOrigin)

        store.store.clearToken(origin)

        assertNull(store.store.loadToken(origin))
        assertEquals("b", store.store.loadToken(otherOrigin))
    }

    @Test
    fun storesTheTokenOnlyInEncryptedForm() = runBlocking {
        val store = newStore("tink-encrypted")

        store.store.saveToken("plain-secret", origin)

        val stored = store.dataStore.data.first()[stringPreferencesKey("token::$origin")]
        assertNotNull(stored)
        assertFalse("token must not be stored in plain text", stored!!.contains("plain-secret"))
    }

    @Test
    fun aCorruptedValueReadsAsSignedOutAndIsCleanedUp() = runBlocking {
        val store = newStore("tink-corrupted")
        val key = stringPreferencesKey("token::$origin")
        store.dataStore.edit { it[key] = "this-is-not-valid-ciphertext" }

        assertNull(store.store.loadToken(origin))
        assertNull(store.dataStore.data.first()[key])
    }

    @Test
    fun savingWorksAgainAfterAValueWasCorrupted() = runBlocking {
        val store = newStore("tink-recover")
        val key = stringPreferencesKey("token::$origin")
        store.dataStore.edit { it[key] = "garbage" }
        assertNull(store.store.loadToken(origin))

        store.store.saveToken("fresh", origin)

        assertEquals("fresh", store.store.loadToken(origin))
    }
}
