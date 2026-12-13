package cn.yokumi.ourtrips.core.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import cn.yokumi.ourtrips.core.common.ApplicationScope
import cn.yokumi.ourtrips.core.common.IoDispatcher
import cn.yokumi.ourtrips.core.common.MainDispatcher
import cn.yokumi.ourtrips.core.data.cache.SnapshotCache
import cn.yokumi.ourtrips.core.media.AndroidPhotoUploadPreparer
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaCacheSeeder
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaLoader
import cn.yokumi.ourtrips.core.media.AuthenticatedMediaPreloader
import cn.yokumi.ourtrips.core.media.AvatarCacheDirectory
import cn.yokumi.ourtrips.core.media.MediaCacheDirectory
import cn.yokumi.ourtrips.core.media.MediaCacheSeeder
import cn.yokumi.ourtrips.core.media.MediaPreloader
import cn.yokumi.ourtrips.core.media.PhotoUploadPreparer
import cn.yokumi.ourtrips.core.network.OurTripsJson
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json

private val Context.ourTripsDataStore: DataStore<Preferences> by preferencesDataStore(name = "ourtrips_preferences")

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(@MainDispatcher mainDispatcher: CoroutineDispatcher): CoroutineScope =
        CoroutineScope(SupervisorJob() + mainDispatcher)

    @Provides
    @Singleton
    fun provideJson(): Json = OurTripsJson.default

    @Provides
    @Singleton
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> = context.ourTripsDataStore

    @Provides
    @Singleton
    fun provideSnapshotCache(
        @ApplicationContext context: Context,
        json: Json,
        @IoDispatcher io: CoroutineDispatcher,
    ): SnapshotCache = SnapshotCache(
        baseDirectory = File(context.cacheDir, "OurTripsSnapshots"),
        json = json,
        io = io,
    )

    @Provides
    @Singleton
    @MediaCacheDirectory
    fun provideMediaBaseDirectory(@ApplicationContext context: Context): File = File(context.cacheDir, "OurTripsMedia")

    @Provides
    @Singleton
    @AvatarCacheDirectory
    fun provideAvatarBaseDirectory(@ApplicationContext context: Context): File =
        File(context.cacheDir, "OurTripsAvatars")

    @Provides
    @Singleton
    fun providePhotoUploadPreparer(
        @ApplicationContext context: Context,
        @IoDispatcher io: CoroutineDispatcher,
    ): PhotoUploadPreparer = AndroidPhotoUploadPreparer(appContext = context, ioDispatcher = io)

    @Provides
    @Singleton
    fun provideMediaCacheSeeder(loader: AuthenticatedMediaLoader): MediaCacheSeeder =
        AuthenticatedMediaCacheSeeder(loader = loader)

    @Provides
    @Singleton
    fun provideMediaPreloader(loader: AuthenticatedMediaLoader): MediaPreloader =
        AuthenticatedMediaPreloader(loader = loader)
}
