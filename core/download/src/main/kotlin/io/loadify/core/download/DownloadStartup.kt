package io.loadify.core.download

import io.loadify.core.data.di.ApplicationScope
import io.loadify.core.data.repository.JobRepository
import io.loadify.core.data.settings.SettingsRepository
import io.loadify.core.download.internal.DownloadCoordinator
import io.loadify.core.model.ErrorCode
import io.loadify.core.model.common.AppDispatchers
import io.loadify.core.model.common.AppLogger
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.getOrNull
import io.loadify.core.storage.StorageWriter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Process start, called once from `Application.onCreate`, all off the main thread:
 *
 * 1. jobs left in-flight by a dead process become INTERRUPTED (staging kept);
 * 2. cancelled rows are purged and staging directories with no resumable job are deleted
 *    (set difference, O(n));
 * 3. with Auto-resume on, interrupted jobs return to the queue (destination problems stay
 *    paused for the user);
 * 4. the coordinator starts, then the daily engine check runs if due.
 */
@Singleton
class DownloadStartup @Inject internal constructor(
    private val jobs: JobRepository,
    private val settings: SettingsRepository,
    private val storage: StorageWriter,
    private val coordinator: DownloadCoordinator,
    private val manager: DownloadManager,
    private val engine: EngineRepository,
    private val locations: StorageLocations,
    @ApplicationScope private val scope: CoroutineScope,
    private val dispatchers: AppDispatchers,
    private val logger: AppLogger,
) {
    fun onAppStart() {
        scope.launch(dispatchers.io) {
            reconcile()
            coordinator.start()
            engine.autoCheckIfDue()
        }
    }

    internal suspend fun reconcile() {
        val interrupted = jobs.interruptTransient().getOrNull() ?: 0
        jobs.purgeCanceled()
        val keep = jobs.stagingToKeep()
        val orphans = storage.stagingUuids() - keep
        orphans.forEach(storage::deleteStaging)
        locations.releaseUnusedGrants()
        logger.info(TAG, "reconciled: $interrupted interrupted, ${orphans.size} orphan staging dirs removed")
        if (settings.settings.first().autoResume) {
            jobs.byStatus(setOf(JobStatus.INTERRUPTED))
                .filter { it.error?.code != ErrorCode.DEST_INVALID && it.error?.code != ErrorCode.NO_SPACE }
                .forEach { manager.resume(it.id) }
        }
    }

    private companion object {
        const val TAG = "Startup"
    }
}
