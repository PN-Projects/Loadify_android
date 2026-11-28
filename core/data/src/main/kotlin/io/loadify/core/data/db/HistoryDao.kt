package io.loadify.core.data.db

import androidx.room.Dao
import androidx.room.Query
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.media.MediaKind
import kotlinx.coroutines.flow.Flow

/** History reads and deletions. */
@Dao
interface HistoryDao {
    /** Keyset page of history: no OFFSET, so deep pages stay O(log n + page). */
    @Query(
        """SELECT * FROM download_job
           WHERE status IN (:statuses) AND media_kind IN (:kinds) AND finished_at IS NOT NULL
             AND (finished_at < :beforeTime OR (finished_at = :beforeTime AND id < :beforeId))
           ORDER BY finished_at DESC, id DESC LIMIT :limit""",
    )
    suspend fun historyPage(
        statuses: List<JobStatus>,
        kinds: List<MediaKind>,
        beforeTime: Long,
        beforeId: Long,
        limit: Int,
    ): List<DownloadJobEntity>

    /** Same keyset page restricted to an FTS4 prefix match. */
    @Query(
        """SELECT j.* FROM download_job AS j JOIN download_job_fts AS f ON j.id = f.rowid
           WHERE download_job_fts MATCH :query
             AND j.status IN (:statuses) AND j.media_kind IN (:kinds) AND j.finished_at IS NOT NULL
             AND (j.finished_at < :beforeTime OR (j.finished_at = :beforeTime AND j.id < :beforeId))
           ORDER BY j.finished_at DESC, j.id DESC LIMIT :limit""",
    )
    suspend fun searchPage(
        query: String,
        statuses: List<JobStatus>,
        kinds: List<MediaKind>,
        beforeTime: Long,
        beforeId: Long,
        limit: Int,
    ): List<DownloadJobEntity>

    @Query(
        "SELECT * FROM download_job WHERE status = 'COMPLETED' ORDER BY finished_at DESC, id DESC LIMIT :limit",
    )
    fun observeRecentCompleted(limit: Int): Flow<List<DownloadJobEntity>>

    @Query("DELETE FROM download_job WHERE id IN (:ids)")
    suspend fun delete(ids: List<Long>): Int

    @Query("SELECT * FROM download_job WHERE status IN ('COMPLETED', 'FAILED', 'CANCELED')")
    suspend fun historyRows(): List<DownloadJobEntity>

    @Query("DELETE FROM download_job WHERE status IN ('COMPLETED', 'FAILED', 'CANCELED')")
    suspend fun clearHistory(): Int
}
