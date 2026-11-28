package io.loadify.core.download.internal

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.loadify.core.download.DownloadManager
import io.loadify.core.download.EngineRepository
import io.loadify.core.download.NetworkMonitor
import io.loadify.core.download.ProbeRepository
import io.loadify.core.download.SavedFiles
import io.loadify.core.download.StorageLocations
import io.loadify.core.engine.resolve.EngineUpdatePolicy
import kotlin.random.Random

@Module
@InstallIn(SingletonComponent::class)
internal abstract class DownloadModule {
    @Binds abstract fun manager(impl: DownloadManagerImpl): DownloadManager

    @Binds abstract fun network(impl: AndroidNetworkMonitor): NetworkMonitor

    @Binds abstract fun notifier(impl: AndroidNotifier): Notifier

    @Binds abstract fun service(impl: AndroidServiceController): ServiceController

    @Binds abstract fun probes(impl: ProbeRepositoryImpl): ProbeRepository

    @Binds abstract fun locations(impl: AndroidStorageLocations): StorageLocations

    @Binds abstract fun savedFiles(impl: StorageSavedFiles): SavedFiles

    @Binds abstract fun engine(impl: EngineRepositoryImpl): EngineRepository

    @Binds abstract fun updatePolicy(impl: EngineRepositoryImpl): EngineUpdatePolicy

    companion object {
        /** Backoff jitter source; replaced by a seeded Random in tests. */
        @Provides fun random(): Random = Random.Default
    }
}
