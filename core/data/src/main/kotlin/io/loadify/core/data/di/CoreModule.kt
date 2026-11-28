package io.loadify.core.data.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.loadify.core.model.common.AppDispatchers
import io.loadify.core.model.common.Clock
import io.loadify.core.model.common.SystemWallClock
import io.loadify.core.model.settings.Settings
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Process-wide infrastructure: dispatchers, clock and the application scope. */
@Module
@InstallIn(SingletonComponent::class)
object CoreModule {
    /**
     * `engine` is bounded to max parallel downloads + 2 so blocking yt-dlp calls (downloads plus a
     * probe and a version check) can never starve other IO work.
     */
    @Provides
    @Singleton
    fun dispatchers(): AppDispatchers = AppDispatchers(
        main = Dispatchers.Main,
        default = Dispatchers.Default,
        io = Dispatchers.IO,
        engine = Dispatchers.IO.limitedParallelism(Settings.MAX_PARALLEL + 2),
    )

    @Provides
    @Singleton
    fun clock(): Clock = SystemWallClock

    @Provides
    @Singleton
    @ApplicationScope
    fun applicationScope(dispatchers: AppDispatchers): CoroutineScope = CoroutineScope(
        SupervisorJob() + dispatchers.default,
    )
}
