package io.loadify.app.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.loadify.app.BuildConfig
import io.loadify.core.data.di.DebugBuild

/** App-level bindings that only `:app` can know. */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @DebugBuild
    fun debugBuild(): Boolean = BuildConfig.DEBUG
}
