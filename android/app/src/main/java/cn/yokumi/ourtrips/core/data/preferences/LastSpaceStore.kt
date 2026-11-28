package cn.yokumi.ourtrips.core.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** 记住每个 (origin, 用户) 上次打开的空间，下次启动时直接恢复。 */
interface LastSpaceStore {
    suspend fun slug(origin: String, userId: String): String?

    suspend fun set(origin: String, userId: String, slug: String)
}

@Singleton
class DataStoreLastSpaceStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : LastSpaceStore {
    override suspend fun slug(origin: String, userId: String): String? =
        dataStore.data
            .catch { error ->
                if (error is IOException) emit(emptyPreferences()) else throw error
            }
            .map { preferences -> preferences[key(origin, userId)] }
            .first()

    override suspend fun set(origin: String, userId: String, slug: String) {
        dataStore.edit { preferences ->
            preferences[key(origin, userId)] = slug
        }
    }

    private fun key(origin: String, userId: String) =
        stringPreferencesKey("ourtrips.lastSpace.$origin::$userId")
}
