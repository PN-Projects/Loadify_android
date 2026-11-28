package io.loadify.core.testing

import io.loadify.core.data.repository.JobRepository
import io.loadify.core.data.repository.NewJob
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.download.Destination
import io.loadify.core.model.download.DownloadJob
import io.loadify.core.model.download.JobId
import io.loadify.core.model.download.JobStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * In-memory [JobRepository] with the same compare-and-set semantics as the Room implementation
 * (verified against Room in `:core:data` tests). All state lives in one StateFlow, so every
 * update is atomic and observers see consistent snapshots.
 */
class FakeJobRepository(private val clock: FakeClock = FakeClock()) : JobRepository {
    private val rows = MutableStateFlow<Map<JobId, DownloadJob>>(emptyMap())
    private val dismissed = MutableStateFlow<Set<JobId>>(emptySet())
    private var nextId = 1L

    val all: List<DownloadJob> get() = rows.value.values.sortedBy { it.id.value }

    /** Inserts a finished row as-is (history, duplicate detection). */
    fun seed(job: DownloadJob) = rows.update { it + (job.id to job) }

    /** Test hook: put a row in an arbitrary state (e.g. RUNNING, to simulate process death). */
    fun force(id: JobId, transform: (DownloadJob) -> DownloadJob) = rows.update {
        it +
            (id to transform(it.getValue(id)))
    }

    override suspend fun create(job: NewJob): Outcome<JobId, AppError> {
        val id = JobId(nextId++)
        rows.update { it + (id to job.toDomain(id, groupId = null)) }
        return Outcome.Ok(id)
    }

    override suspend fun createGroup(
        title: String,
        sourceUrl: String,
        jobs: List<NewJob>,
    ): Outcome<List<JobId>, AppError> {
        val groupId = nextId * GROUP_OFFSET
        val ids = jobs.map { job ->
            val id = JobId(nextId++)
            rows.update { it + (id to job.toDomain(id, groupId)) }
            id
        }
        return Outcome.Ok(ids)
    }

    override suspend fun get(id: JobId): DownloadJob? = rows.value[id]

    override fun observe(id: JobId): Flow<DownloadJob?> = rows.map { it[id] }

    override fun observeActive(): Flow<List<DownloadJob>> = rows.map { map ->
        map.values
            .filter { it.status in JobStatus.ACTIVE || (it.status == JobStatus.FAILED && it.id !in dismissed.value) }
            .sortedWith(compareByDescending<DownloadJob> { it.priority }.thenBy { it.createdAt }.thenBy { it.id.value })
    }

    override suspend fun dismiss(id: JobId): Outcome<Unit, AppError> {
        dismissed.update { it + id }
        return Outcome.Ok(Unit)
    }

    override suspend fun byStatus(statuses: Set<JobStatus>): List<DownloadJob> = all.filter { it.status in statuses }

    override suspend fun transition(
        id: JobId,
        from: JobStatus,
        to: JobStatus,
        startedAt: Long?,
        finishedAt: Long?,
        error: AppError?,
        errorLog: String?,
    ): Outcome<Boolean, AppError> {
        var applied = false
        rows.update { map ->
            val row = map[id]
            if (row == null || row.status != from) return@update map
            applied = true
            map +
                (
                    id to
                        row.copy(
                            status = to,
                            startedAt = startedAt ?: row.startedAt,
                            finishedAt = finishedAt,
                            error = error,
                            errorLog = errorLog,
                        )
                    )
        }
        if (applied && to == JobStatus.FAILED) dismissed.update { it - id }
        return Outcome.Ok(applied)
    }

    override suspend fun complete(
        id: JobId,
        from: JobStatus,
        finalUri: String,
        finalName: String,
        sizeBytes: Long,
        finishedAt: Long,
    ): Outcome<Boolean, AppError> {
        var applied = false
        rows.update { map ->
            val row = map[id]
            if (row == null || row.status != from) return@update map
            applied = true
            map + (
                id to row.copy(
                    status = JobStatus.COMPLETED,
                    finalUri = finalUri,
                    finalName = finalName,
                    totalBytes = sizeBytes,
                    downloadedBytes = sizeBytes,
                    finishedAt = finishedAt,
                    error = null,
                    errorLog = null,
                )
                )
        }
        return Outcome.Ok(applied)
    }

    override suspend fun checkpoint(id: JobId, downloadedBytes: Long, totalBytes: Long?): Outcome<Unit, AppError> =
        Outcome.Ok(force(id) { it.copy(downloadedBytes = downloadedBytes, totalBytes = totalBytes ?: it.totalBytes) })

    override suspend fun setRetryCount(id: JobId, count: Int): Outcome<Unit, AppError> = Outcome.Ok(
        force(id) {
            it.copy(retryCount = count)
        },
    )

    override suspend fun setPriority(id: JobId, priority: Int): Outcome<Unit, AppError> = Outcome.Ok(
        force(id) {
            it.copy(priority = priority)
        },
    )

    override suspend fun setDestination(id: JobId, destination: Destination): Outcome<Unit, AppError> =
        Outcome.Ok(force(id) { it.copy(destination = destination) })

    override suspend fun interruptTransient(): Outcome<Int, AppError> {
        var count = 0
        rows.update { map ->
            map.mapValues { (_, row) ->
                if (row.status in
                    JobStatus.TRANSIENT
                ) {
                    row.copy(status = JobStatus.INTERRUPTED).also { count++ }
                } else {
                    row
                }
            }
        }
        return Outcome.Ok(count)
    }

    override suspend fun stagingToKeep(): Set<String> =
        all.filterNot { it.status == JobStatus.COMPLETED || it.status == JobStatus.CANCELED }.map { it.uuid }.toSet()

    override suspend fun latestCompletedFor(canonicalKey: String): DownloadJob? =
        all.filter { it.canonicalKey == canonicalKey && it.status == JobStatus.COMPLETED }.maxByOrNull {
            it.finishedAt
                ?: 0
        }

    override suspend fun purgeCanceled(): Outcome<Int, AppError> {
        val canceled = rows.value.values.count { it.status == JobStatus.CANCELED }
        rows.update { map -> map.filterValues { it.status != JobStatus.CANCELED } }
        return Outcome.Ok(canceled)
    }

    private fun NewJob.toDomain(id: JobId, groupId: Long?) = DownloadJob(
        id = id, uuid = uuid, sourceUrl = sourceUrl, probeUrl = probeUrl, canonicalKey = canonicalKey, host = host,
        extractor = extractor, title = title, uploader = uploader, thumbnailUrl = thumbnailUrl,
        durationSec = durationSec,
        mediaKind = mediaKind, selection = selection, engineArgs = engineArgs, playlistItem = playlistItem,
        destination = destination, finalUri = null, finalName = null, totalBytes = estimatedBytes, downloadedBytes = 0,
        status = JobStatus.QUEUED, error = null, errorLog = null, priority = priority, retryCount = 0,
        groupId = groupId,
        groupIndex = groupIndex,
        createdAt = clock.nowMillis().also {
            clock.advanceBy(1)
        },
        startedAt = null, finishedAt = null,
    )

    private companion object {
        const val GROUP_OFFSET = 1_000_000L
    }
}
