package io.loadify.core.data.repository

import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.download.Destination
import io.loadify.core.model.download.DownloadJob
import io.loadify.core.model.download.JobId
import io.loadify.core.model.download.JobStatus
import kotlinx.coroutines.flow.Flow

/**
 * Durable job state for the download core. Room is the single source of
 * truth; status changes are compare-and-set so they can only apply from the expected state.
 */
interface JobRepository {
    suspend fun create(job: NewJob): Outcome<JobId, AppError>

    /** Creates a playlist group and its jobs in one transaction. */
    suspend fun createGroup(title: String, sourceUrl: String, jobs: List<NewJob>): Outcome<List<JobId>, AppError>

    suspend fun get(id: JobId): DownloadJob?

    fun observe(id: JobId): Flow<DownloadJob?>

    /** Jobs shown on the Active screen (in progress + undismissed failures), priority desc then oldest first. */
    fun observeActive(): Flow<List<DownloadJob>>

    /** Hides a failed job from the Active screen; it stays in History. */
    suspend fun dismiss(id: JobId): Outcome<Unit, AppError>

    suspend fun byStatus(statuses: Set<JobStatus>): List<DownloadJob>

    /**
     * Moves [id] from [from] to [to]. Returns `Ok(false)` when the row was no longer in [from]
     * (a concurrent change won), so callers never act on a stale state.
     */
    suspend fun transition(
        id: JobId,
        from: JobStatus,
        to: JobStatus,
        startedAt: Long? = null,
        finishedAt: Long? = null,
        error: AppError? = null,
        errorLog: String? = null,
    ): Outcome<Boolean, AppError>

    suspend fun complete(
        id: JobId,
        from: JobStatus,
        finalUri: String,
        finalName: String,
        sizeBytes: Long,
        finishedAt: Long,
    ): Outcome<Boolean, AppError>

    suspend fun checkpoint(id: JobId, downloadedBytes: Long, totalBytes: Long?): Outcome<Unit, AppError>

    suspend fun setRetryCount(id: JobId, count: Int): Outcome<Unit, AppError>

    suspend fun setPriority(id: JobId, priority: Int): Outcome<Unit, AppError>

    suspend fun setDestination(id: JobId, destination: Destination): Outcome<Unit, AppError>

    /** Process-death reconciliation. Returns rows changed. */
    suspend fun interruptTransient(): Outcome<Int, AppError>

    /** Staging directory names that must be kept (everything not completed or cancelled). */
    suspend fun stagingToKeep(): Set<String>

    suspend fun latestCompletedFor(canonicalKey: String): DownloadJob?

    /** Removes CANCELED rows (never displayed). Returns rows removed. */
    suspend fun purgeCanceled(): Outcome<Int, AppError>
}
