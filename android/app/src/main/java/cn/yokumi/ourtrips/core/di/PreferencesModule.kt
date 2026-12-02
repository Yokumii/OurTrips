package cn.yokumi.ourtrips.core.di

import cn.yokumi.ourtrips.core.data.preferences.DataStoreLastSpaceStore
import cn.yokumi.ourtrips.core.data.preferences.LastSpaceStore
import cn.yokumi.ourtrips.feature.map.DataStoreMapSettingsStore
import cn.yokumi.ourtrips.feature.map.MapSettingsStore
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

    @Binds
    @Singleton
    abstract fun bindMapSettingsStore(implementation: DataStoreMapSettingsStore): MapSettingsStore
}
