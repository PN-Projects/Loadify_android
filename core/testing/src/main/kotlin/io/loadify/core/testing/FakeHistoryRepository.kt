package io.loadify.core.testing

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import io.loadify.core.data.repository.HistoryFilter
import io.loadify.core.data.repository.HistoryRepository
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.download.DownloadJob
import io.loadify.core.model.download.JobId
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.media.MediaKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * In-memory history over [jobs], paged by a real [Pager] and filtered and ordered like the Room
 * implementation (newest first). A new pager starts whenever [jobs] changes, like Room invalidation.
 */
class FakeHistoryRepository : HistoryRepository {
    val jobs = MutableStateFlow<List<DownloadJob>>(emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun pages(
        filter: HistoryFilter,
        query: String,
    ): Flow<PagingData<DownloadJob>> = jobs.flatMapLatest { all ->
        val rows = all.filter { it.status == JobStatus.COMPLETED || it.status == JobStatus.FAILED }
            .filter { matches(it, filter) }
            .filter { query.isBlank() || it.title.contains(query.trim(), ignoreCase = true) }
            .sortedByDescending { it.finishedAt ?: it.createdAt }
        // A real Pager over the list, so paging test helpers see genuine load states.
        Pager(PagingConfig(pageSize = PAGE_SIZE)) { ListPagingSource(rows) }.flow
    }

    override fun recentCompleted(limit: Int): Flow<List<DownloadJob>> = jobs.map { all ->
        all.filter { it.status == JobStatus.COMPLETED }.sortedByDescending { it.finishedAt ?: 0 }.take(limit)
    }

    override suspend fun remove(ids: List<JobId>): Outcome<Int, AppError> {
        val set = ids.toSet()
        val before = jobs.value.size
        jobs.update { list -> list.filterNot { it.id in set } }
        return Outcome.Ok(before - jobs.value.size)
    }

    override suspend fun clear(): Outcome<List<DownloadJob>, AppError> {
        val removed = jobs.value.filter { it.status.isTerminal }
        jobs.update { list -> list.filterNot { it.status.isTerminal } }
        return Outcome.Ok(removed)
    }

    private fun matches(job: DownloadJob, filter: HistoryFilter): Boolean = when (filter) {
        HistoryFilter.ALL -> true
        HistoryFilter.VIDEO -> job.mediaKind == MediaKind.VIDEO && job.status == JobStatus.COMPLETED
        HistoryFilter.AUDIO -> job.mediaKind == MediaKind.AUDIO && job.status == JobStatus.COMPLETED
        HistoryFilter.FAILED -> job.status == JobStatus.FAILED
    }

    /** Index-keyed source over a fixed list. */
    private class ListPagingSource(private val rows: List<DownloadJob>) : PagingSource<Int, DownloadJob>() {
        override fun getRefreshKey(state: PagingState<Int, DownloadJob>): Int? = state.anchorPosition

        override suspend fun load(params: LoadParams<Int>): LoadResult<Int, DownloadJob> {
            val start = (params.key ?: 0).coerceIn(0, rows.size)
            val end = (start + params.loadSize).coerceAtMost(rows.size)
            return LoadResult.Page(
                data = rows.subList(start, end),
                prevKey = if (start == 0) null else (start - params.loadSize).coerceAtLeast(0),
                nextKey = if (end >= rows.size) null else end,
            )
        }
    }

    private companion object {
        const val PAGE_SIZE = 20
    }
}
