package cn.yokumi.ourtrips.core.di

import cn.yokumi.ourtrips.core.security.SessionStore
import cn.yokumi.ourtrips.core.security.TinkSessionStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SecurityModule {

    @Binds
    @Singleton
    abstract fun bindSessionStore(implementation: TinkSessionStore): SessionStore
}
