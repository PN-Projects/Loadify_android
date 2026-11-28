package io.loadify.core.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import androidx.room.withTransaction
import io.loadify.core.algo.search.FtsQuery
import io.loadify.core.data.db.LoadifyDatabase
import io.loadify.core.data.db.dbCall
import io.loadify.core.data.db.toDomain
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.download.DownloadJob
import io.loadify.core.model.download.JobId
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.media.MediaKind
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class RoomHistoryRepository @Inject constructor(
    private val db: LoadifyDatabase,
) : HistoryRepository {

    override fun pages(filter: HistoryFilter, query: String): Flow<PagingData<DownloadJob>> {
        val (statuses, kinds) = when (filter) {
            HistoryFilter.ALL -> listOf(JobStatus.COMPLETED, JobStatus.FAILED) to MediaKind.entries
            HistoryFilter.VIDEO -> listOf(JobStatus.COMPLETED) to listOf(MediaKind.VIDEO)
            HistoryFilter.AUDIO -> listOf(JobStatus.COMPLETED) to listOf(MediaKind.AUDIO)
            HistoryFilter.FAILED -> listOf(JobStatus.FAILED) to MediaKind.entries
        }
        val fts = FtsQuery.build(query)
        return Pager(
            config = PagingConfig(pageSize = PAGE_SIZE, prefetchDistance = PAGE_SIZE, enablePlaceholders = false),
            pagingSourceFactory = { HistoryPagingSource(db, statuses, kinds, fts) },
        ).flow.map { page -> page.map { it.toDomain() } }
    }

    override fun recentCompleted(limit: Int): Flow<List<DownloadJob>> =
        db.history().observeRecentCompleted(limit).map { rows -> rows.map { it.toDomain() } }

    override suspend fun remove(ids: List<JobId>): Outcome<Int, AppError> = dbCall {
        db.history().delete(ids.map { it.value })
    }

    override suspend fun clear(): Outcome<List<DownloadJob>, AppError> = dbCall {
        db.withTransaction {
            val rows = db.history().historyRows()
            db.history().clearHistory()
            rows.map { it.toDomain() }
        }
    }

    private companion object {
        const val PAGE_SIZE = 40
    }
}
