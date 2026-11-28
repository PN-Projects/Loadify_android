package io.loadify.core.data.repository

import androidx.room.withTransaction
import io.loadify.core.data.db.JobDao
import io.loadify.core.data.db.JobGroupEntity
import io.loadify.core.data.db.LoadifyDatabase
import io.loadify.core.data.db.dbCall
import io.loadify.core.data.db.storedUri
import io.loadify.core.data.db.toDomain
import io.loadify.core.data.db.toEntity
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.Clock
import io.loadify.core.model.download.Destination
import io.loadify.core.model.download.DownloadJob
import io.loadify.core.model.download.JobId
import io.loadify.core.model.download.JobStatus
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class RoomJobRepository @Inject constructor(
    private val db: LoadifyDatabase,
    private val clock: Clock,
) : JobRepository {
    private val dao: JobDao get() = db.jobs()

    override suspend fun create(job: NewJob): Outcome<JobId, AppError> =
        dbCall { JobId(dao.insert(job.toEntity(clock.nowMillis(), groupId = null))) }

    override suspend fun createGroup(
        title: String,
        sourceUrl: String,
        jobs: List<NewJob>,
    ): Outcome<List<JobId>, AppError> =
        dbCall {
            db.withTransaction {
                val now = clock.nowMillis()
                val groupId = dao.insertGroup(
                    JobGroupEntity(sourceUrl = sourceUrl, title = title, itemCount = jobs.size, createdAt = now),
                )
                dao.insertAll(jobs.map { it.toEntity(now, groupId) }).map(::JobId)
            }
        }

    override suspend fun get(id: JobId): DownloadJob? = dao.get(id.value)?.toDomain()

    override fun observe(id: JobId): Flow<DownloadJob?> = dao.observe(id.value).map { it?.toDomain() }

    override fun observeActive(): Flow<List<DownloadJob>> =
        dao.observeActive(JobStatus.ACTIVE.toList()).map { rows -> rows.map { it.toDomain() } }

    override suspend fun dismiss(id: JobId): Outcome<Unit, AppError> = dbCall { dao.dismiss(id.value) }

    override suspend fun byStatus(statuses: Set<JobStatus>): List<DownloadJob> =
        dao.getByStatus(statuses.toList()).map { it.toDomain() }

    override suspend fun transition(
        id: JobId,
        from: JobStatus,
        to: JobStatus,
        startedAt: Long?,
        finishedAt: Long?,
        error: AppError?,
        errorLog: String?,
    ): Outcome<Boolean, AppError> = dbCall {
        dao.transition(
            id = id.value,
            from = from,
            to = to,
            startedAt = startedAt,
            finishedAt = finishedAt,
            errorCode = error?.code?.name,
            errorDetail = error?.detail?.take(MAX_DETAIL),
            errorLog = errorLog?.take(MAX_LOG),
        ) == 1
    }

    override suspend fun complete(
        id: JobId,
        from: JobStatus,
        finalUri: String,
        finalName: String,
        sizeBytes: Long,
        finishedAt: Long,
    ): Outcome<Boolean, AppError> = dbCall {
        dao.complete(id.value, from, finalUri, finalName, sizeBytes, finishedAt) ==
            1
    }

    override suspend fun checkpoint(id: JobId, downloadedBytes: Long, totalBytes: Long?): Outcome<Unit, AppError> =
        dbCall { dao.checkpoint(id.value, downloadedBytes, totalBytes) }

    override suspend fun setRetryCount(id: JobId, count: Int): Outcome<Unit, AppError> =
        dbCall { dao.setRetryCount(id.value, count) }

    override suspend fun setPriority(id: JobId, priority: Int): Outcome<Unit, AppError> =
        dbCall { dao.setPriority(id.value, priority) }

    override suspend fun setDestination(id: JobId, destination: Destination): Outcome<Unit, AppError> =
        dbCall { dao.setDestination(id.value, destination.type.name, destination.storedUri()) }

    override suspend fun interruptTransient(): Outcome<Int, AppError> =
        dbCall { dao.interruptTransient(JobStatus.TRANSIENT.toList()) }

    override suspend fun stagingToKeep(): Set<String> = dao.uuidsKeepingStaging().toHashSet()

    override suspend fun latestCompletedFor(canonicalKey: String): DownloadJob? =
        dao.latestCompletedFor(canonicalKey)?.toDomain()

    override suspend fun purgeCanceled(): Outcome<Int, AppError> = dbCall { dao.purgeCanceled() }

    private companion object {
        const val MAX_DETAIL = 500
        const val MAX_LOG = 8_000
    }
}
