package io.loadify.core.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import androidx.room.RoomDatabase
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.loadify.core.data.db.Converters
import io.loadify.core.data.db.LoadifyDatabase
import io.loadify.core.data.logging.FileLogExporter
import io.loadify.core.data.logging.LogExporter
import io.loadify.core.data.logging.RingFileLogger
import io.loadify.core.data.repository.HistoryRepository
import io.loadify.core.data.repository.JobRepository
import io.loadify.core.data.repository.RoomHistoryRepository
import io.loadify.core.data.repository.RoomJobRepository
import io.loadify.core.data.settings.DataStoreSettingsRepository
import io.loadify.core.data.settings.SettingsRepository
import io.loadify.core.model.common.AppDispatchers
import io.loadify.core.model.common.AppLogger
import io.loadify.core.model.common.Clock
import java.io.File
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope

@Module
@InstallIn(SingletonComponent::class)
internal abstract class DataModule {
    @Binds abstract fun jobs(impl: RoomJobRepository): JobRepository

    @Binds abstract fun history(impl: RoomHistoryRepository): HistoryRepository

    @Binds abstract fun settings(impl: DataStoreSettingsRepository): SettingsRepository

    @Binds abstract fun logs(impl: FileLogExporter): LogExporter

    companion object {
        /** WAL journal: readers (UI) never block the checkpointing writer (download service). */
        @Provides
        @Singleton
        fun database(@ApplicationContext context: Context, logger: AppLogger): LoadifyDatabase {
            Converters.corruptRowListener = { logger.error("Database", "undecodable column value", it) }
            return Room.databaseBuilder(context, LoadifyDatabase::class.java, LoadifyDatabase.NAME)
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                .build()
        }

        /** A corrupt settings file is replaced with defaults instead of crashing. */
        @Provides
        @Singleton
        fun settingsStore(
            @ApplicationContext context: Context,
            @ApplicationScope scope: CoroutineScope,
        ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = scope,
            produceFile = { context.preferencesDataStoreFile("settings") },
        )

        @Provides
        fun appLogger(logger: RingFileLogger): AppLogger = logger

        @Provides
        @Singleton
        fun logger(
            @ApplicationContext context: Context,
            clock: Clock,
            @ApplicationScope scope: CoroutineScope,
            dispatchers: AppDispatchers,
            @DebugBuild debug: Boolean,
        ): RingFileLogger = RingFileLogger(
            File(context.filesDir, "logs"),
            clock,
            scope,
            dispatchers.io,
            mirrorToLogcat = debug,
        )
    }
}
