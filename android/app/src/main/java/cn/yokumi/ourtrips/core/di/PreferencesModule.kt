package cn.yokumi.ourtrips.core.di

import cn.yokumi.ourtrips.core.data.preferences.DataStoreLastSpaceStore
import cn.yokumi.ourtrips.core.data.preferences.LastSpaceStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class PreferencesModule {

    @Binds
    @Singleton
    abstract fun bindLastSpaceStore(implementation: DataStoreLastSpaceStore): LastSpaceStore
}
