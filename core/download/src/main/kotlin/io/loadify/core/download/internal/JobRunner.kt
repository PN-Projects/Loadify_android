package io.loadify.core.download.internal

import io.loadify.core.algo.job.JobEvent
import io.loadify.core.algo.job.JobStateMachine
import io.loadify.core.algo.progress.CheckpointGate
import io.loadify.core.algo.progress.SpeedEtaEstimator
import io.loadify.core.algo.retry.Backoff
import io.loadify.core.data.repository.JobRepository
import io.loadify.core.data.settings.SettingsRepository
import io.loadify.core.download.NetworkMonitor
import io.loadify.core.engine.DownloadRequest
import io.loadify.core.engine.EngineEvent
import io.loadify.core.engine.YtDlpEngine
import io.loadify.core.model.AppError
import io.loadify.core.model.ErrorCode
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.AppLogger
import io.loadify.core.model.common.Clock
import io.loadify.core.model.download.DownloadJob
import io.loadify.core.model.download.DownloadStage
import io.loadify.core.model.download.JobId
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.download.Progress
import io.loadify.core.model.getOrNull
import io.loadify.core.model.media.MediaKind
import io.loadify.core.model.settings.Settings
import io.loadify.core.storage.StorageWriter
import java.io.File
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Runs one job to a settled state:
 *
 * ```
 * QUEUED→PREPARING, pre-flight (network, destination, free space)
 * engine attempts with the typed retry policy
 * → FINALIZING: verified copy to the destination → COMPLETED, staging deleted
 * cancellation: PAUSE keeps staging, CANCEL deletes it, NETWORK/TIMEOUT interrupt (resumable)
 * ```
 *
 * Every status change goes through [JobStateMachine] and a compare-and-set in Room, so a runner
 * that lost a race (e.g. the user cancelled meanwhile) never overwrites the newer state.
 */
internal class JobRunner @Inject constructor(
    private val engine: YtDlpEngine,
    private val storage: StorageWriter,
    private val jobs: JobRepository,
    private val settings: SettingsRepository,
    private val bus: ProgressBus,
    private val notifier: Notifier,
    private val network: NetworkMonitor,
    private val clock: Clock,
    private val random: Random,
    private val logger: AppLogger,
) {
    private sealed interface Attempt {
        data class Done(val files: List<File>) : Attempt

        data class Failed(val error: AppError, val log: String) : Attempt

        data object Offline : Attempt
    }

    /** Mutable per-run state, confined to this run's coroutine. */
    private inner class Run(val job: DownloadJob, var status: JobStatus) {
        val estimator = SpeedEtaEstimator()
        val gate = CheckpointGate()
        var stage = DownloadStage.DOWNLOADING
        var lastBytes = job.downloadedBytes
        var lastProgress: Progress? = null

        /** Applies [event] through the state machine and a Room compare-and-set. */
        suspend fun move(event: JobEvent, error: AppError? = null, log: String? = null): Boolean {
            val next = JobStateMachine.next(status, event) ?: return false
            val applied = jobs.transition(
                id = job.id,
                from = status,
                to = next,
                finishedAt = if (next.isTerminal) clock.nowMillis() else null,
                error = error,
                errorLog = log,
            ).getOrNull() == true
            if (applied) status = next
            return applied
        }
    }

    suspend fun run(id: JobId) {
        val job = jobs.get(id) ?: return
        val claimed = jobs.transition(
            id,
            JobStatus.QUEUED,
            JobStatus.PREPARING,
            startedAt =
                job.startedAt ?: clock.nowMillis(),
        )
        if (claimed.getOrNull() != true) return
        val run = Run(job, JobStatus.PREPARING)
        try {
            execute(run)
        } catch (e: CancellationException) {
            withContext(NonCancellable) { onCancelled(run, (e as? JobCancellation)?.reason) }
            throw e
        } catch (e: Throwable) {
            // A defect must not leave the job stuck "running": settle it as a visible failure.
            logger.error(TAG, "runner defect for job ${id.value}", e)
            withContext(NonCancellable) { fail(run, AppError.Unknown(e, e.javaClass.simpleName), log = "") }
        } finally {
            bus.clear(id)
        }
    }

    private suspend fun execute(run: Run) {
        val config = settings.settings.first()
        preflight(run.job, config)?.let { blocked ->
            settle(run, blocked)
            return
        }
        when (val result = downloadWithRetries(run, config)) {
            is Attempt.Done -> finalize(run, result.files)
            is Attempt.Failed -> fail(run, result.error, result.log)
            Attempt.Offline -> run.move(JobEvent.INTERRUPT, AppError.NoNetwork(detail = WAITING_NETWORK))
        }
    }

    /** Why a job cannot start now, as the event + error to settle with; null when it may run. */
    private suspend fun preflight(job: DownloadJob, config: Settings): Pair<JobEvent, AppError>? {
        val net = network.state.value
        if (!net.connected) return JobEvent.INTERRUPT to AppError.NoNetwork(detail = WAITING_NETWORK)
        if (config.wifiOnly && !net.unmetered) return JobEvent.INTERRUPT to AppError.NoNetwork(detail = WAITING_WIFI)
        val invalid = (storage.validate(job.destination) as? Outcome.Err)?.error
        if (invalid != null) return JobEvent.PAUSE to invalid
        return spaceShortfall(job)?.let { JobEvent.FAIL to it }
    }

    /**
     * Staging needs `remaining × 1.1 + 100 MB` (`× 2.1` when audio and video are merged,
     * since both streams and the merged output coexist); the destination needs `total × 1.1 + 100 MB`.
     * Unknown sizes or volumes skip the check rather than guess.
     */
    private suspend fun spaceShortfall(job: DownloadJob): AppError? {
        val total = job.totalBytes ?: job.selection.estimatedBytes ?: return null
        val remaining = (total - job.downloadedBytes).coerceAtLeast(0)
        // Separate audio, or a preset selector (which picks video+audio streams), means a merge step.
        val merges = job.mediaKind == MediaKind.VIDEO &&
            (job.selection.audioFormatId != null || job.selection.videoFormatId == null)
        val stagingNeed = (remaining * if (merges) MERGE_FACTOR else COPY_FACTOR).toLong() + MARGIN_BYTES
        val stagingFree = storage.freeStagingBytes()
        if (stagingFree < stagingNeed) return AppError.NoSpace(stagingNeed, stagingFree, detail = "staging")
        val destNeed = (total * COPY_FACTOR).toLong() + MARGIN_BYTES
        val destFree = storage.freeBytes(job.destination).getOrNull() ?: return null
        return if (destFree < destNeed) AppError.NoSpace(destNeed, destFree, detail = "destination") else null
    }

    private suspend fun downloadWithRetries(run: Run, config: Settings): Attempt {
        val backoff = Backoff(random = random)
        var attempt = 0
        var serial = 0
        var simplified = false
        var fallback = false
        var bytesAtLastFailure = run.lastBytes
        while (true) {
            val request = request(run.job, config, serial++, simplified, fallback)
            val failed = when (val end = runOnce(run, request)) {
                is EngineEvent.Completed -> return Attempt.Done(end.files)
                is EngineEvent.Failed -> end
                else -> EngineEvent.Failed(AppError.Unknown(detail = "engine ended without a result"), "")
            }
            val error = failed.error
            if (error is AppError.NoNetwork && !network.state.value.connected) return Attempt.Offline
            // A burst of real progress means the failure is not persistent; start counting again.
            if (run.lastBytes - bytesAtLastFailure > PROGRESS_RESET_BYTES) attempt = 0
            bytesAtLastFailure = run.lastBytes
            val wait = if (error.retryable && attempt < error.code.autoRetryLimit) {
                backoff.delayMillis(attempt, (error as? AppError.RateLimited)?.retryAfterSec)
            } else {
                null
            }
            if (wait == null) return Attempt.Failed(error, failed.logTail)
            when (error.code) {
                ErrorCode.POSTPROCESS_FAILED -> simplified = true
                ErrorCode.FORMAT_UNAVAILABLE -> fallback = true
                else -> Unit
            }
            attempt++
            jobs.setRetryCount(run.job.id, run.job.retryCount + attempt)
            logger.info(TAG, "job ${run.job.id.value}: ${error.code} → retry $attempt in ${wait}ms")
            delay(wait)
        }
    }

    private suspend fun request(
        job: DownloadJob,
        config: Settings,
        serial: Int,
        simplified: Boolean,
        fallback: Boolean,
    ) =
        DownloadRequest(
            processId = "${job.uuid}-$serial",
            url = job.probeUrl,
            selection = job.selection.copy(embedMetadata = config.embedMetadata && job.selection.embedMetadata),
            stagingDir = withContext(NonCancellable) { storage.stagingDir(job.uuid) },
            filenameTemplate = config.filenameTemplate,
            playlistItem = job.playlistItem,
            speedLimitKbps = config.speedLimitKbps,
            turbo = config.turboAria2c,
            extraArgs = job.engineArgs,
            extractorArgs = config.extractorArgs,
            simplifiedPostprocessing = simplified,
            formatFallback = fallback,
        )

    /** One engine process; returns its terminal event. */
    private suspend fun runOnce(run: Run, request: DownloadRequest): EngineEvent? {
        var terminal: EngineEvent? = null
        engine.download(request).collect { event ->
            when (event) {
                is EngineEvent.Progress -> onProgress(run, event)
                is EngineEvent.Stage -> onStage(run, event.stage)
                is EngineEvent.Completed, is EngineEvent.Failed -> terminal = event
            }
        }
        return terminal
    }

    private suspend fun onProgress(run: Run, event: EngineEvent.Progress) {
        if (run.status == JobStatus.PREPARING) run.move(JobEvent.ENGINE_STARTED)
        val now = clock.monotonicNanos()
        val estimate = run.estimator.sample(now, event.downloadedBytes, event.totalBytes)
        val total = event.totalBytes?.takeIf { it > 0 }
        val percent = total?.let { (event.downloadedBytes * PERCENT / it).coerceIn(0f, PERCENT) }
        val progress = Progress(
            downloadedBytes = event.downloadedBytes,
            totalBytes = total,
            percent = percent,
            speedBytesPerSec = estimate.speedBytesPerSec ?: event.engineSpeed,
            etaSec = estimate.etaSec ?: event.engineEtaSec,
            stage = run.stage,
        )
        run.lastBytes = event.downloadedBytes
        run.lastProgress = progress
        bus.update(run.job.id, progress)
        if (run.gate.shouldWrite(now, percent, run.stage)) jobs.checkpoint(run.job.id, event.downloadedBytes, total)
    }

    private suspend fun onStage(run: Run, stage: DownloadStage) {
        run.stage = stage
        if (stage.isPostProcessing) {
            if (run.status == JobStatus.PREPARING) run.move(JobEvent.ENGINE_STARTED)
            if (run.status == JobStatus.RUNNING) run.move(JobEvent.POST_PROCESS)
        }
        val base = run.lastProgress ?: Progress.Initial
        bus.update(run.job.id, base.copy(stage = stage, speedBytesPerSec = null, etaSec = null))
        run.gate.force(clock.monotonicNanos(), base.percent, stage)
    }

    private suspend fun finalize(run: Run, files: List<File>) {
        if (!run.move(JobEvent.FINALIZE)) return
        val primary = files.first()
        when (val saved = storage.save(primary, run.job.destination, primary.name, run.job.mediaKind)) {
            is Outcome.Err -> {
                val error = saved.error
                // Destination problems keep the staged file: the user frees space or picks a new folder.
                if (error.code == ErrorCode.NO_SPACE || error.code == ErrorCode.DEST_INVALID) {
                    settle(run, JobEvent.PAUSE to error)
                } else {
                    fail(run, error, log = "")
                }
            }

            is Outcome.Ok -> {
                files.drop(1).forEach { sidecar ->
                    val result = storage.save(sidecar, run.job.destination, sidecar.name, kind = null)
                    if (result is Outcome.Err) {
                        logger.warn(
                            TAG,
                            "sidecar ${sidecar.extension} not saved: ${result.error.code}",
                        )
                    }
                }
                val value = saved.value
                val completed = jobs.complete(
                    run.job.id,
                    JobStatus.FINALIZING,
                    value.uri,
                    value.displayName,
                    value.sizeBytes,
                    clock.nowMillis(),
                )
                if (completed.getOrNull() == true) {
                    run.status = JobStatus.COMPLETED
                    storage.deleteStaging(run.job.uuid)
                    notifier.completed(run.job, value.uri, value.displayName)
                }
            }
        }
    }

    private suspend fun settle(run: Run, blocked: Pair<JobEvent, AppError>) {
        val (event, error) = blocked
        when (event) {
            JobEvent.FAIL -> fail(run, error, log = "")
            JobEvent.PAUSE -> if (run.move(JobEvent.PAUSE, error)) notifier.failed(run.job, error)
            else -> run.move(event, error)
        }
    }

    private suspend fun fail(run: Run, error: AppError, log: String) {
        if (run.move(JobEvent.FAIL, error, log)) notifier.failed(run.job, error)
    }

    private suspend fun onCancelled(run: Run, reason: CancelReason?) {
        when (reason) {
            CancelReason.PAUSE -> run.move(JobEvent.PAUSE)
            CancelReason.CANCEL -> if (run.move(JobEvent.CANCEL)) storage.deleteStaging(run.job.uuid)
            CancelReason.NETWORK -> run.move(JobEvent.INTERRUPT, AppError.NoNetwork(detail = WAITING_NETWORK))
            CancelReason.SYSTEM_TIMEOUT, null -> run.move(JobEvent.INTERRUPT)
        }
    }

    companion object {
        const val WAITING_NETWORK = "waiting for network"
        const val WAITING_WIFI = "waiting for Wi-Fi"
        private const val TAG = "JobRunner"
        private const val PERCENT = 100f
        private const val COPY_FACTOR = 1.1
        private const val MERGE_FACTOR = 2.1
        private const val MARGIN_BYTES = 100L * 1000 * 1000
        private const val PROGRESS_RESET_BYTES = 5L * 1000 * 1000
    }
}
