package cn.yokumi.ourtrips.core.security

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first

/**
 * 用 Tink 的 AES-GCM 加密令牌后再存储，密钥由 Android Keystore 保护，密文存在 DataStore。
 */
@Singleton
class TinkSessionStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>,
) : SessionStore {

    override suspend fun loadToken(origin: String): String? {
        val key = tokenKey(origin)
        val stored = dataStore.data
            .catch { error ->
                if (error is IOException) emit(emptyPreferences()) else throw error
            }
            .first()[key]
            ?: return null

        val token = try {
            requireAead().decrypt(
                Base64.decode(stored, Base64.NO_WRAP),
                associatedData(origin),
            ).decodeToString()
        } catch (error: GeneralSecurityException) {
            // 主密钥失效或密文损坏：按未登录处理，用户重新登录即可。
            null
        } catch (error: IllegalArgumentException) {
            null
        }
        if (token == null) {
            clearToken(origin)
        }
        return token
    }

    override suspend fun saveToken(token: String, origin: String) {
        val cipher = try {
            requireAead().encrypt(token.encodeToByteArray(), associatedData(origin))
        } catch (error: GeneralSecurityException) {
            // 加密不可用时本次会话只在内存中保持登录，不落盘。
            return
        }
        dataStore.edit { preferences ->
            preferences[tokenKey(origin)] = Base64.encodeToString(cipher, Base64.NO_WRAP)
        }
    }

    override suspend fun clearToken(origin: String) {
        dataStore.edit { preferences ->
            preferences -= tokenKey(origin)
        }
    }

    private fun tokenKey(origin: String) = stringPreferencesKey("token::${origin.lowercase()}")

    private fun associatedData(origin: String): ByteArray = "bearer::${origin.lowercase()}".encodeToByteArray()

    @Throws(GeneralSecurityException::class)
    private fun requireAead(): Aead = AndroidKeysetManager.Builder()
        .withSharedPref(context, KEYSET_NAME, KEYSET_PREFERENCES)
        .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
        .withMasterKeyUri(MASTER_KEY_URI)
        .build()
        .keysetHandle
        .getPrimitive(RegistryConfiguration.get(), Aead::class.java)

    private companion object {
        const val KEYSET_NAME = "cn.yokumi.ourtrips.session"
        const val KEYSET_PREFERENCES = "cn.yokumi.ourtrips.session.keyset"
        const val MASTER_KEY_URI = "android-keystore://ourtrips_session_master_key"

        init {
            AeadConfig.register()
        }
    }
}
