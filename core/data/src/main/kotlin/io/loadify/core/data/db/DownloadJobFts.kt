package io.loadify.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions

/**
 * External-content FTS4 index over title, uploader and URL. Room generates the
 * triggers that keep it in sync with `download_job`; `rowid` equals `download_job.id`.
 */
@Fts4(contentEntity = DownloadJobEntity::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "download_job_fts")
data class DownloadJobFts(
    val title: String,
    val uploader: String?,
    @ColumnInfo(name = "source_url") val sourceUrl: String,
)
