package io.loadify.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** `job_group`: playlist jobs share a group so Active can collapse them. */
@Entity(tableName = "job_group")
data class JobGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "source_url") val sourceUrl: String,
    val title: String,
    @ColumnInfo(name = "item_count") val itemCount: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)
