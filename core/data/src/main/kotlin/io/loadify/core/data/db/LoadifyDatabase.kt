package io.loadify.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

/**
 * Schema version 1. Every future change ships a tested `Migration`; release builds
 * never fall back to destructive migration.
 */
@Database(
    entities = [DownloadJobEntity::class, JobGroupEntity::class, DownloadJobFts::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class LoadifyDatabase : RoomDatabase() {
    abstract fun jobs(): JobDao

    abstract fun history(): HistoryDao

    companion object {
        const val NAME = "loadify.db"
    }
}
