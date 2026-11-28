package io.loadify.core.download.internal

import io.loadify.core.algo.job.JobEvent
import io.loadify.core.algo.job.JobStateMachine
import io.loadify.core.algo.schedule.JobScheduler
import io.loadify.core.data.di.ApplicationScope
import io.loadify.core.data.repository.JobRepository
import io.loadify.core.data.settings.SettingsRepository
import io.loadify.core.download.NetworkMonitor
import io.loadify.core.download.NetworkState
import io.loadify.core.download.StorageLocations
import io.loadify.core.model.common.AppDispatchers
import io.loadify.core.model.common.AppLogger
import io.loadify.core.model.download.DownloadJob
import io.loadify.core.model.download.JobId
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.getOrNull
import io.loadify.core.model.settings.Settings
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns which jobs run. All scheduling state is confined to one single-threaded
 * dispatcher ([confined]), so the O(log n) [JobScheduler] needs no locks and every decision sees
 * a consistent view. `dispatch` is idempotent and runs on every relevant event: submit, finish,
 * settings change, connectivity change.
 *
 * Runners execute in their own child coroutines; cancelling one carries a [CancelReason] so the
 * runner can tell pause from cancel from a lost network.
 */
@Singleton
internal class DownloadCoordinator @Inject constructor(
    private val jobs: JobRepository,
    private val settings: SettingsRepository,
    private val network: NetworkMonitor,
    private val runner: JobRunner,
    private val service: ServiceController,
    private val locations: StorageLocations,
    @ApplicationScope appScope: CoroutineScope,
    private val dispatchers: AppDispatchers,
    private val logger: AppLogger,
) {
    data class State(val running: Set<JobId>, val queued: Int) {
        val idle: Boolean get() = running.isEmpty() && queued == 0
    }

    enum class StopResult { STOPPED_RUNNING, REMOVED_FROM_QUEUE, NOT_SCHEDULED }

    private val confined = dispatchers.default.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob(appScope.coroutineContext[Job]) + dispatchers.default)
    private val scheduler = JobScheduler(Settings.DEFAULT_PARALLEL)
    private val running = HashMap<JobId, Job>()
    private val parkedForNetwork = HashSet<JobId>()
    private var wifiOnly = true
    private var net = NetworkState(connected = true, unmetered = true)
    private var started = false
    private val mutableState = MutableStateFlow(State(emptySet(), 0))

    val state: StateFlow<State> = mutableState.asStateFlow()

    /** Idempotent: loads queued jobs and starts reacting to settings and connectivity. */
    suspend fun start() = withContext(confined) {
        if (started) return@withContext
        started = true
        jobs.byStatus(setOf(JobStatus.QUEUED)).forEach(::enqueueLocked)
        scope.launch(confined) {
            settings.settings.map { it.maxParallel to it.wifiOnly }.distinctUntilChanged().collect { (parallel, wifi) ->
                scheduler.maxParallel = parallel
                wifiOnly = wifi
                reevaluateLocked()
            }
        }
        scope.launch(confined) {
            network.state.collect {
                net = it
                reevaluateLocked()
            }
        }
        dispatchLocked()
    }

    /** Schedules a job that is QUEUED in Room. */
    suspend fun submit(id: JobId) = withContext(confined) {
        val job = jobs.get(id) ?: return@withContext
        if (job.status == JobStatus.QUEUED && id !in running) {
            enqueueLocked(job)
            dispatchLocked()
        }
    }

    /** Stops [id]: a running job is cancelled with [reason]; a queued one just leaves the queue. */
    suspend fun stop(id: JobId, reason: CancelReason): StopResult = withContext(confined) {
        val job = running[id]
        when {
            job != null -> {
                job.cancel(JobCancellation(reason))
                StopResult.STOPPED_RUNNING
            }

            scheduler.cancel(id.value) -> StopResult.REMOVED_FROM_QUEUE.also { publishLocked() }

            else -> StopResult.NOT_SCHEDULED
        }
    }

    /** Waits until a cancelled runner has settled its job (so callers observe the final state). */
    suspend fun awaitSettled(id: JobId) {
        val job = withContext(confined) { running[id] } ?: return
        job.join()
    }

    suspend fun reprioritise(id: JobId, priority: Int) = withContext(confined) {
        if (scheduler.reprioritise(id.value, priority)) dispatchLocked()
    }

    /** Android's foreground-service timeout or "Pause all": stop everything that runs. */
    suspend fun interruptAll(reason: CancelReason) = withContext(confined) {
        running.values.forEach { it.cancel(JobCancellation(reason)) }
    }

    /**
     * Idempotent: a job that is already running is never queued again. Startup can see the same
     * job twice (auto-resume submits it while `start` reads QUEUED rows from Room); before this
     * guard that duplicate crashed the process on every relaunch (found in manual testing).
     */
    private fun enqueueLocked(job: DownloadJob) {
        if (job.id in running || scheduler.isRunning(job.id.value)) return
        scheduler.enqueue(JobScheduler.Entry(job.id.value, job.host, job.priority, job.createdAt))
    }

    private val constraintsMet: Boolean get() = net.connected && (!wifiOnly || net.unmetered)

    /** Parks running jobs when constraints are lost; resumes parked ones when they return. */
    private fun reevaluateLocked() {
        if (!constraintsMet) {
            running.forEach { (id, job) ->
                parkedForNetwork += id
                job.cancel(JobCancellation(CancelReason.NETWORK))
            }
        } else if (parkedForNetwork.isNotEmpty()) {
            val resume = parkedForNetwork.toList()
            parkedForNetwork.clear()
            scope.launch(confined) { resume.forEach { resumeParkedLocked(it) } }
        }
        dispatchLocked()
    }

    private suspend fun resumeParkedLocked(id: JobId) {
        // The runner may still be settling the interruption; wait so the state is INTERRUPTED.
        running[id]?.join()
        val job = jobs.get(id) ?: return
        val next = JobStateMachine.next(job.status, JobEvent.RESUME) ?: return
        if (jobs.transition(id, job.status, next).getOrNull() == true) {
            jobs.get(id)?.let(::enqueueLocked)
            dispatchLocked()
        }
    }

    /**
     * Nothing starts before [start]: until then the real network state and the Wi-Fi-only setting
     * are unknown, so a job submitted early (auto-resume) could otherwise start on mobile data.
     */
    private fun dispatchLocked() {
        if (started && constraintsMet) scheduler.dispatch().forEach(::launchLocked)
        publishLocked()
        if (!mutableState.value.idle) service.ensureRunning()
    }

    private fun launchLocked(entry: JobScheduler.Entry) {
        val id = JobId(entry.id)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                runner.run(id)
            } finally {
                withContext(NonCancellable + confined) {
                    running.remove(id)
                    scheduler.finished(entry.id)
                    dispatchLocked()
                }
                // A finished job may have been the last user of a one-off folder grant.
                scope.launch { locations.releaseUnusedGrants() }
            }
        }
        running[id] = job
        job.start()
        logger.debug(TAG, "started job ${entry.id} (${entry.host}), running=${running.size}")
    }

    private fun publishLocked() {
        mutableState.value = State(running.keys.toSet(), scheduler.queuedCount)
    }

    private companion object {
        const val TAG = "Coordinator"
    }
}
