package io.loadify.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.media.MediaKind
import kotlinx.coroutines.flow.Flow

/**
 * Job lifecycle queries for the download core. Every query is index-backed.
 * Status changes are compare-and-set
 * (`WHERE status = :from`) so a stale writer can never clobber a newer state: the caller learns
 * from the returned row count whether its transition applied.
 */
@Dao
interface JobDao {
    @Insert
    suspend fun insert(job: DownloadJobEntity): Long

    @Insert
    suspend fun insertAll(jobs: List<DownloadJobEntity>): List<Long>

    @Insert
    suspend fun insertGroup(group: JobGroupEntity): Long

    @Query("SELECT * FROM job_group WHERE id = :id")
    suspend fun group(id: Long): JobGroupEntity?

    @Query("SELECT * FROM download_job WHERE id = :id")
    suspend fun get(id: Long): DownloadJobEntity?

    @Query("SELECT * FROM download_job WHERE id = :id")
    fun observe(id: Long): Flow<DownloadJobEntity?>

    /** Active screen: in-progress jobs plus failed ones not yet dismissed. */
    @Query(
        """SELECT * FROM download_job
           WHERE status IN (:statuses) OR (status = 'FAILED' AND active_dismissed = 0)
           ORDER BY priority DESC, created_at ASC, id ASC""",
    )
    fun observeActive(statuses: List<JobStatus>): Flow<List<DownloadJobEntity>>

    @Query("UPDATE download_job SET active_dismissed = 1 WHERE id = :id")
    suspend fun dismiss(id: Long)

    @Query("SELECT * FROM download_job WHERE status IN (:statuses) ORDER BY priority DESC, created_at ASC, id ASC")
    suspend fun getByStatus(statuses: List<JobStatus>): List<DownloadJobEntity>

    @Query(
        """UPDATE download_job SET status = :to, started_at = COALESCE(:startedAt, started_at),
           finished_at = :finishedAt, error_code = :errorCode, error_detail = :errorDetail, error_log = :errorLog,
           active_dismissed = 0
           WHERE id = :id AND status = :from""",
    )
    // Room binds query parameters individually; a parameter object is not possible for @Query.
    @Suppress("LongParameterList")
    suspend fun transition(
        id: Long,
        from: JobStatus,
        to: JobStatus,
        startedAt: Long?,
        finishedAt: Long?,
        errorCode: String?,
        errorDetail: String?,
        errorLog: String?,
    ): Int

    @Query(
        """UPDATE download_job SET status = 'COMPLETED', final_uri = :finalUri, final_name = :finalName,
           total_bytes = :sizeBytes, downloaded_bytes = :sizeBytes, finished_at = :finishedAt,
           error_code = NULL, error_detail = NULL, error_log = NULL
           WHERE id = :id AND status = :from""",
    )
    suspend fun complete(
        id: Long,
        from: JobStatus,
        finalUri: String,
        finalName: String,
        sizeBytes: Long,
        finishedAt: Long,
    ): Int

    @Query(
        """UPDATE download_job SET downloaded_bytes = :downloaded, total_bytes = COALESCE(:total, total_bytes)
           WHERE id = :id""",
    )
    suspend fun checkpoint(id: Long, downloaded: Long, total: Long?)

    @Query("UPDATE download_job SET retry_count = :count WHERE id = :id")
    suspend fun setRetryCount(id: Long, count: Int)

    @Query("UPDATE download_job SET priority = :priority WHERE id = :id")
    suspend fun setPriority(id: Long, priority: Int)

    @Query("UPDATE download_job SET dest_type = :type, dest_uri = :uri WHERE id = :id")
    suspend fun setDestination(id: Long, type: String, uri: String?)

    /** Reconciler: in-flight states become INTERRUPTED after process death. */
    @Query("UPDATE download_job SET status = 'INTERRUPTED' WHERE status IN (:transient)")
    suspend fun interruptTransient(transient: List<JobStatus>): Int

    /** Duplicate detection (F12): latest completed download of the same canonical link. */
    @Query(
        """SELECT * FROM download_job WHERE canonical_key = :key AND status = 'COMPLETED'
           ORDER BY finished_at DESC, id DESC LIMIT 1""",
    )
    suspend fun latestCompletedFor(key: String): DownloadJobEntity?

    /** Jobs whose staging directory must survive (everything that can still continue or retry). */
    @Query("SELECT uuid FROM download_job WHERE status NOT IN ('COMPLETED', 'CANCELED')")
    suspend fun uuidsKeepingStaging(): List<String>

    /** Cancelled jobs are never shown anywhere; the reconciler removes them at startup. */
    @Query("DELETE FROM download_job WHERE status = 'CANCELED'")
    suspend fun purgeCanceled(): Int
}
