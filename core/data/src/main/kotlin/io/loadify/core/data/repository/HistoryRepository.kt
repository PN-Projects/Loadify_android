package io.loadify.core.data.repository

import androidx.paging.PagingData
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.download.DownloadJob
import io.loadify.core.model.download.JobId
import kotlinx.coroutines.flow.Flow

/** History tab filters. */
enum class HistoryFilter { ALL, VIDEO, AUDIO, FAILED }

/** Finished downloads: paged, searchable, newest first. */
interface HistoryRepository {
    /** Keyset-paged history; [query] is free text (sanitised into an FTS prefix query). */
    fun pages(filter: HistoryFilter, query: String): Flow<PagingData<DownloadJob>>

    /** The last few completed items for the Get screen's "Recently kept". */
    fun recentCompleted(limit: Int): Flow<List<DownloadJob>>

    suspend fun remove(ids: List<JobId>): Outcome<Int, AppError>

    /** Deletes every history row and returns them, so the caller can also delete files if asked. */
    suspend fun clear(): Outcome<List<DownloadJob>, AppError>
}
