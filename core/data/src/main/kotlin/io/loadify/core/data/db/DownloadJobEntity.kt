package io.loadify.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import io.loadify.core.model.download.DestinationType
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.media.FormatSelection
import io.loadify.core.model.media.MediaKind

/**
 * `download_job`. Indices serve, in order: the scheduler pull, history keyset
 * pagination, duplicate detection, playlist grouping and per-host counts.
 *
 * Columns added beyond the spec table: [probeUrl], [engineArgs], [playlistItem],
 * [errorLog], [activeDismissed].
 */
@Entity(
    tableName = "download_job",
    foreignKeys = [
        ForeignKey(
            entity = JobGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["group_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(
            value = ["status", "priority", "created_at"],
            orders = [Index.Order.ASC, Index.Order.DESC, Index.Order.ASC],
        ),
        Index(value = ["finished_at", "id"], orders = [Index.Order.DESC, Index.Order.DESC]),
        Index(value = ["canonical_key"]),
        Index(value = ["group_id", "group_index"]),
        Index(value = ["host", "status"]),
    ],
)
data class DownloadJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String,
    @ColumnInfo(name = "source_url") val sourceUrl: String,
    @ColumnInfo(name = "probe_url") val probeUrl: String,
    @ColumnInfo(name = "canonical_key") val canonicalKey: String,
    val host: String,
    val extractor: String?,
    val title: String,
    val uploader: String?,
    @ColumnInfo(name = "thumbnail_url") val thumbnailUrl: String?,
    @ColumnInfo(name = "duration_sec") val durationSec: Long?,
    @ColumnInfo(name = "media_kind") val mediaKind: MediaKind,
    @ColumnInfo(name = "selection_json") val selection: FormatSelection,
    @ColumnInfo(name = "engine_args") val engineArgs: List<String>,
    @ColumnInfo(name = "playlist_item") val playlistItem: Int?,
    @ColumnInfo(name = "dest_type") val destType: DestinationType,
    @ColumnInfo(name = "dest_uri") val destUri: String?,
    @ColumnInfo(name = "final_uri") val finalUri: String?,
    @ColumnInfo(name = "final_name") val finalName: String?,
    @ColumnInfo(name = "total_bytes") val totalBytes: Long?,
    @ColumnInfo(name = "downloaded_bytes", defaultValue = "0") val downloadedBytes: Long = 0,
    val status: JobStatus,
    @ColumnInfo(name = "error_code") val errorCode: String?,
    @ColumnInfo(name = "error_detail") val errorDetail: String?,
    @ColumnInfo(name = "error_log") val errorLog: String?,
    @ColumnInfo(defaultValue = "0") val priority: Int = 0,
    @ColumnInfo(name = "retry_count", defaultValue = "0") val retryCount: Int = 0,
    /** A FAILED job stays on the Active screen until the user dismisses it. */
    @ColumnInfo(name = "active_dismissed", defaultValue = "0") val activeDismissed: Boolean = false,
    @ColumnInfo(name = "group_id") val groupId: Long?,
    @ColumnInfo(name = "group_index") val groupIndex: Int?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "started_at") val startedAt: Long?,
    @ColumnInfo(name = "finished_at") val finishedAt: Long?,
)
