package io.loadify.core.testing

import io.loadify.core.download.ActiveJob
import io.loadify.core.download.DownloadManager
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.download.Destination
import io.loadify.core.model.download.JobId
import io.loadify.core.model.media.FormatSelection
import io.loadify.core.model.media.PlaylistEntry
import io.loadify.core.model.media.ProbeResult
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** Records every command; [active] is what `observeActive` emits; [enqueueError] fails enqueues. */
class FakeDownloadManager : DownloadManager {
    data class Enqueued(
        val probe: ProbeResult,
        val selection: FormatSelection,
        val destination: Destination?,
        val count: Int,
    )

    val enqueued = CopyOnWriteArrayList<Enqueued>()
    val commands = CopyOnWriteArrayList<String>()
    val active = MutableStateFlow<List<ActiveJob>>(emptyList())
    var enqueueError: AppError? = null
    private val ids = AtomicLong()

    override suspend fun enqueue(
        probe: ProbeResult.Single,
        selection: FormatSelection,
        destination: Destination?,
    ): Outcome<JobId, AppError> {
        enqueueError?.let { return Outcome.Err(it) }
        enqueued += Enqueued(probe, selection, destination, 1)
        return Outcome.Ok(JobId(ids.incrementAndGet()))
    }

    override suspend fun enqueuePlaylist(
        probe: ProbeResult.Playlist,
        entries: List<PlaylistEntry>,
        preset: FormatSelection,
        destination: Destination?,
    ): Outcome<List<JobId>, AppError> {
        enqueueError?.let { return Outcome.Err(it) }
        enqueued += Enqueued(probe, preset, destination, entries.size)
        return Outcome.Ok(entries.map { JobId(ids.incrementAndGet()) })
    }

    override suspend fun pause(id: JobId) {
        commands += "pause:${id.value}"
    }

    override suspend fun resume(id: JobId) {
        commands += "resume:${id.value}"
    }

    override suspend fun cancel(id: JobId) {
        commands += "cancel:${id.value}"
    }

    override suspend fun retry(id: JobId) {
        commands += "retry:${id.value}"
    }

    override suspend fun dismiss(id: JobId) {
        commands += "dismiss:${id.value}"
    }

    override suspend fun setPriority(id: JobId, priority: Int) {
        commands += "priority:${id.value}=$priority"
    }

    override suspend fun pauseAll() {
        commands += "pauseAll"
    }

    override fun observeActive(): Flow<List<ActiveJob>> = active

    override suspend fun changeDestination(id: JobId, destination: Destination) {
        commands += "destination:${id.value}"
    }
}
