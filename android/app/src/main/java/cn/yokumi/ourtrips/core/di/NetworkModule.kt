package cn.yokumi.ourtrips.core.di

import cn.yokumi.ourtrips.core.network.ApiClient
import cn.yokumi.ourtrips.core.network.KtorApiClient
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class NetworkModule {

    @Binds
    @Singleton
    abstract fun bindApiClient(implementation: KtorApiClient): ApiClient
}
