package io.loadify.core.download.internal

import io.loadify.core.algo.job.JobEvent
import io.loadify.core.algo.job.JobStateMachine
import io.loadify.core.algo.url.HostRules
import io.loadify.core.algo.url.UrlNormalizer
import io.loadify.core.algo.url.WebUrl
import io.loadify.core.data.repository.JobRepository
import io.loadify.core.data.repository.NewJob
import io.loadify.core.download.ActiveJob
import io.loadify.core.download.DownloadManager
import io.loadify.core.download.StorageLocations
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.Clock
import io.loadify.core.model.download.Destination
import io.loadify.core.model.download.JobId
import io.loadify.core.model.getOrNull
import io.loadify.core.model.media.FormatSelection
import io.loadify.core.model.media.PlaylistEntry
import io.loadify.core.model.media.ProbeResult
import io.loadify.core.model.onOk
import io.loadify.core.storage.StorageWriter
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/**
 * Commands from the UI. Running jobs are stopped through the coordinator (the runner settles
 * their state); jobs that are not running are moved directly with a state-machine-checked
 * compare-and-set.
 */
internal class DownloadManagerImpl @Inject constructor(
    private val jobs: JobRepository,
    private val locations: StorageLocations,
    private val coordinator: DownloadCoordinator,
    private val storage: StorageWriter,
    private val bus: ProgressBus,
    private val clock: Clock,
) : DownloadManager {

    override suspend fun enqueue(
        probe: ProbeResult.Single,
        selection: FormatSelection,
        destination: Destination?,
    ): Outcome<JobId, AppError> {
        val info = probe.info
        val job = NewJob(
            uuid = UUID.randomUUID().toString(),
            sourceUrl = probe.sourceUrl,
            probeUrl = probe.probeUrl,
            canonicalKey = UrlNormalizer.canonicalKey(probe.sourceUrl) ?: probe.probeUrl,
            host = hostOf(probe.probeUrl),
            extractor = info.extractor,
            title = info.title,
            uploader = info.uploader,
            thumbnailUrl = info.thumbnailUrl,
            durationSec = info.durationSec,
            mediaKind = selection.kind,
            selection = selection,
            engineArgs = probe.engineArgs,
            playlistItem = null,
            destination = destination ?: locations.default(),
            estimatedBytes = selection.estimatedBytes,
        )
        return jobs.create(job).onOk { coordinator.submit(it) }
    }

    override suspend fun enqueuePlaylist(
        probe: ProbeResult.Playlist,
        entries: List<PlaylistEntry>,
        preset: FormatSelection,
        destination: Destination?,
    ): Outcome<List<JobId>, AppError> {
        val dest = destination ?: locations.default()
        val newJobs = entries.map { entry ->
            // Items without their own URL (carousel slides) download from the playlist by index.
            val url = if (entry.requiresPlaylistIndex) probe.probeUrl else entry.url
            NewJob(
                uuid = UUID.randomUUID().toString(),
                sourceUrl = if (entry.requiresPlaylistIndex) probe.sourceUrl else entry.url,
                probeUrl = url,
                canonicalKey = (UrlNormalizer.canonicalKey(url) ?: url) +
                    if (entry.requiresPlaylistIndex) "#item=${entry.index}" else "",
                host = hostOf(url),
                extractor = null,
                title = entry.title,
                uploader = probe.info.uploader,
                thumbnailUrl = entry.thumbnailUrl,
                durationSec = entry.durationSec,
                mediaKind = preset.kind,
                selection = preset.copy(estimatedBytes = entry.sizeEstimateBytes),
                engineArgs = probe.engineArgs,
                playlistItem = entry.index.takeIf { entry.requiresPlaylistIndex },
                destination = dest,
                estimatedBytes = entry.sizeEstimateBytes,
                groupIndex = entry.index,
            )
        }
        return jobs.createGroup(probe.info.title, probe.sourceUrl, newJobs).onOk { ids ->
            ids.forEach { coordinator.submit(it) }
        }
    }

    override suspend fun pause(id: JobId) {
        if (coordinator.stop(id, CancelReason.PAUSE) != DownloadCoordinator.StopResult.STOPPED_RUNNING) {
            move(id, JobEvent.PAUSE)
        }
    }

    override suspend fun resume(id: JobId) {
        if (move(id, JobEvent.RESUME)) coordinator.submit(id)
    }

    override suspend fun cancel(id: JobId) {
        if (coordinator.stop(id, CancelReason.CANCEL) == DownloadCoordinator.StopResult.STOPPED_RUNNING) {
            coordinator.awaitSettled(id)
        } else {
            val job = jobs.get(id) ?: return
            if (move(id, JobEvent.CANCEL)) storage.deleteStaging(job.uuid)
        }
    }

    override suspend fun retry(id: JobId) {
        if (move(id, JobEvent.RETRY)) {
            jobs.setRetryCount(id, 0)
            coordinator.submit(id)
        }
    }

    override suspend fun dismiss(id: JobId) {
        jobs.dismiss(id)
    }

    override suspend fun setPriority(id: JobId, priority: Int) {
        jobs.setPriority(id, priority)
        coordinator.reprioritise(id, priority)
    }

    override suspend fun pauseAll() {
        jobs.observeActive().first().forEach { pause(it.id) }
    }

    override fun observeActive(): Flow<List<ActiveJob>> =
        combine(jobs.observeActive(), bus.all) { rows, live -> rows.map { ActiveJob(it, live[it.id]) } }

    override suspend fun changeDestination(id: JobId, destination: Destination) {
        jobs.setDestination(id, destination)
        resume(id)
    }

    /** Applies [event] to a job that is not running. Returns whether the transition applied. */
    private suspend fun move(id: JobId, event: JobEvent): Boolean {
        val job = jobs.get(id) ?: return false
        val next = JobStateMachine.next(job.status, event) ?: return false
        val finishedAt = if (next.isTerminal) clock.nowMillis() else null
        return jobs.transition(id, job.status, next, finishedAt = finishedAt).getOrNull() == true
    }

    private fun hostOf(url: String): String = WebUrl.parse(url)?.host?.let(HostRules::bareHost) ?: UNKNOWN_HOST

    private companion object {
        const val UNKNOWN_HOST = "unknown"
    }
}
