package io.loadify.core.data.repository

import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.room.InvalidationTracker
import io.loadify.core.data.db.DownloadJobEntity
import io.loadify.core.data.db.LoadifyDatabase
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.media.MediaKind

/** Position after the last loaded row: `(finished_at, id)`, both descending. */
internal data class HistoryCursor(val finishedAt: Long, val id: Long)

/**
 * Keyset pagination for History. Each page is one index range scan
 * `(finished_at, id) < cursor`, so page k costs O(log n + page) regardless of depth, unlike OFFSET
 * which scans and discards k·page rows. Invalidated by Room whenever `download_job` changes.
 *
 * Refresh restarts from the newest row (no reverse keyset); the list keeps scroll position by
 * stable item keys.
 */
internal class HistoryPagingSource(
    private val db: LoadifyDatabase,
    private val statuses: List<JobStatus>,
    private val kinds: List<MediaKind>,
    private val ftsQuery: String?,
) : PagingSource<HistoryCursor, DownloadJobEntity>() {

    private val observer = object : InvalidationTracker.Observer(arrayOf(TABLE)) {
        override fun onInvalidated(tables: Set<String>) {
            invalidate()
        }
    }

    init {
        db.invalidationTracker.addObserver(observer)
        registerInvalidatedCallback { db.invalidationTracker.removeObserver(observer) }
    }

    override suspend fun load(params: LoadParams<HistoryCursor>): LoadResult<HistoryCursor, DownloadJobEntity> {
        val cursor = params.key ?: HistoryCursor(Long.MAX_VALUE, Long.MAX_VALUE)
        return try {
            val dao = db.history()
            val rows = if (ftsQuery == null) {
                dao.historyPage(statuses, kinds, cursor.finishedAt, cursor.id, params.loadSize)
            } else {
                dao.searchPage(ftsQuery, statuses, kinds, cursor.finishedAt, cursor.id, params.loadSize)
            }
            val last = rows.lastOrNull()
            val next = if (rows.size == params.loadSize && last?.finishedAt != null) {
                HistoryCursor(requireNotNull(last.finishedAt), last.id)
            } else {
                null
            }
            LoadResult.Page(data = rows, prevKey = null, nextKey = next)
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: android.database.SQLException) {
            // Paging surfaces this as a LoadState.Error the screen renders as an error state.
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<HistoryCursor, DownloadJobEntity>): HistoryCursor? = null

    private companion object {
        const val TABLE = "download_job"
    }
}
