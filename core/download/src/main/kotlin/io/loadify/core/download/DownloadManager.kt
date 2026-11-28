package io.loadify.core.download

import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.download.Destination
import io.loadify.core.model.download.DownloadJob
import io.loadify.core.model.download.JobId
import io.loadify.core.model.download.Progress
import io.loadify.core.model.media.FormatSelection
import io.loadify.core.model.media.PlaylistEntry
import io.loadify.core.model.media.ProbeResult
import kotlinx.coroutines.flow.Flow

/**
 * The download API for features: features never touch the engine, storage or the
 * service directly. Every command is validated by the job state machine and is idempotent.
 */
interface DownloadManager {
    /** Queues one item. [destination] overrides the default location for this download only. */
    suspend fun enqueue(
        probe: ProbeResult.Single,
        selection: FormatSelection,
        destination: Destination? = null,
    ): Outcome<JobId, AppError>

    /** Queues chosen playlist items as one group with a shared quality preset (flow C). */
    suspend fun enqueuePlaylist(
        probe: ProbeResult.Playlist,
        entries: List<PlaylistEntry>,
        preset: FormatSelection,
        destination: Destination? = null,
    ): Outcome<List<JobId>, AppError>

    /** Keeps partial data; resumable later. */
    suspend fun pause(id: JobId)

    suspend fun resume(id: JobId)

    /** Stops the job and deletes its partial data. */
    suspend fun cancel(id: JobId)

    /** FAILED → QUEUED with the retry counter reset. */
    suspend fun retry(id: JobId)

    /** Hides a failed job from the Active screen. */
    suspend fun dismiss(id: JobId)

    /** Higher runs first (drag-to-reorder on Active). */
    suspend fun setPriority(id: JobId, priority: Int)

    suspend fun pauseAll()

    /** Active screen model: durable rows merged with live progress. */
    fun observeActive(): Flow<List<ActiveJob>>

    /** A destination problem left this job paused: the user picked [destination]; resume there. */
    suspend fun changeDestination(id: JobId, destination: Destination)
}

/** One Active-screen row: the durable job and its live progress (null when not running). */
data class ActiveJob(val job: DownloadJob, val progress: Progress?)
