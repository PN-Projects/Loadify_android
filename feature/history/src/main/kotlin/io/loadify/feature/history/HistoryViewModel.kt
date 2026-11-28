package io.loadify.feature.history

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.SavedStateHandleSaveableApi
import androidx.lifecycle.viewmodel.compose.saveable
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.insertSeparators
import androidx.paging.map
import dagger.hilt.android.lifecycle.HiltViewModel
import io.loadify.core.algo.search.DayKey
import io.loadify.core.data.repository.HistoryFilter
import io.loadify.core.data.repository.HistoryRepository
import io.loadify.core.download.DownloadManager
import io.loadify.core.download.JobText
import io.loadify.core.download.SavedFiles
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.Clock
import io.loadify.core.model.download.DownloadJob
import io.loadify.core.model.download.JobId
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.media.MediaKind
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One History row. [missing]: the saved file is gone ("File missing"). */
@Immutable
data class HistoryItem(
    val id: Long,
    val title: String,
    val meta: String,
    val thumbnailUrl: String?,
    val isAudio: Boolean,
    val failed: Boolean,
    val missing: Boolean,
    val uri: String?,
    val mime: String,
    val sourceUrl: String,
    /** Local epoch day it finished (or was created), for the day separators. */
    val day: Long,
)

/** A paged list entry: a day label or a row. */
sealed interface HistoryEntry {
    val key: String

    data class Day(val label: String) : HistoryEntry {
        override val key: String get() = "d:$label"
    }

    data class Row(val item: HistoryItem) : HistoryEntry {
        override val key: String get() = "r:${item.id}"
    }
}

@Immutable
data class HistoryUiState(
    val filter: HistoryFilter = HistoryFilter.ALL,
    val searching: Boolean = false,
    val actionsFor: HistoryItem? = null,
    val confirmClear: Boolean = false,
)

sealed interface HistoryEffect {
    data class Open(val uri: String, val mime: String) : HistoryEffect

    data class Share(val uri: String, val mime: String) : HistoryEffect

    data class CopyLink(val url: String) : HistoryEffect

    data class Analyze(val url: String) : HistoryEffect

    data class Message(val text: String) : HistoryEffect

    /** File state changed without a database change: reload the visible pages. */
    data object Refresh : HistoryEffect
}

/**
 * History: keyset-paged rows from Room, FTS search debounced while
 * typing, filters, day separators inserted between neighbours whose local day differs (O(1)
 * per row), and missing-file detection done per loaded page off the main thread.
 */
@OptIn(SavedStateHandleSaveableApi::class, ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val history: HistoryRepository,
    private val manager: DownloadManager,
    private val files: SavedFiles,
    private val clock: Clock,
) : ViewModel() {
    val query: TextFieldState by savedState.saveable(saver = TextFieldState.Saver) { TextFieldState() }

    private val filter = savedState.getMutableStateFlow(FILTER_KEY, HistoryFilter.ALL)
    private val actionsFor = MutableStateFlow<HistoryItem?>(null)
    private val confirmClear = MutableStateFlow(false)
    private val zone: ZoneId = ZoneId.systemDefault()
    private val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

    /** The current text at once, then edits debounced while typing. */
    private val queryText: Flow<String> = snapshotFlow { query.text.toString().trim() }
        .drop(1)
        .debounce(SEARCH_DEBOUNCE_MS)
        .onStart { emit(query.text.toString().trim()) }
        .distinctUntilChanged()

    val entries: Flow<PagingData<HistoryEntry>> = combine(filter, queryText, ::Pair)
        .flatMapLatest { (f, q) -> history.pages(f, q) }
        .map { page -> withDays(page.map { job -> HistoryEntry.Row(item(job)) }) }
        .cachedIn(viewModelScope)

    private val effects = Channel<HistoryEffect>(Channel.BUFFERED)
    val effect: Flow<HistoryEffect> = effects.receiveAsFlow()

    val state: StateFlow<HistoryUiState> = combine(filter, queryText, actionsFor, confirmClear) { f, q, a, c ->
        HistoryUiState(
            filter = f,
            searching = q.isNotEmpty() || f != HistoryFilter.ALL,
            actionsFor = a,
            confirmClear = c,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), HistoryUiState())

    fun onFilter(value: HistoryFilter) {
        filter.value = value
    }

    fun onOpen(item: HistoryItem) {
        when {
            item.failed -> onShowActions(item)

            item.missing || item.uri == null -> effects.trySend(
                HistoryEffect.Message("This file was moved or deleted."),
            )

            else -> effects.trySend(HistoryEffect.Open(item.uri, item.mime))
        }
    }

    fun onShowActions(item: HistoryItem) {
        actionsFor.value = item
    }

    fun onHideActions() {
        actionsFor.value = null
    }

    fun onShare(item: HistoryItem) = act {
        if (item.uri !=
            null
        ) {
            effects.send(HistoryEffect.Share(item.uri, item.mime))
        }
    }

    fun onCopyLink(item: HistoryItem) = act { effects.send(HistoryEffect.CopyLink(item.sourceUrl)) }

    fun onDownloadAgain(item: HistoryItem) = act { effects.send(HistoryEffect.Analyze(item.sourceUrl)) }

    fun onRetry(item: HistoryItem) = act {
        manager.retry(JobId(item.id))
        effects.send(HistoryEffect.Message("Retrying. Follow it in Active."))
    }

    fun onDeleteFile(item: HistoryItem) = act {
        val uri = item.uri ?: return@act
        when (val deleted = files.delete(uri)) {
            is Outcome.Ok -> {
                effects.send(HistoryEffect.Message("File deleted"))
                effects.send(HistoryEffect.Refresh)
            }

            is Outcome.Err -> effects.send(HistoryEffect.Message(deleted.error.message))
        }
    }

    fun onRemove(item: HistoryItem) = act { history.remove(listOf(JobId(item.id))) }

    fun onClear() {
        confirmClear.value = true
    }

    fun onDismissClear() {
        confirmClear.value = false
    }

    /** Clears every row; files are deleted only if the user ticked it (default off). */
    fun onConfirmClear(deleteFiles: Boolean) {
        confirmClear.value = false
        viewModelScope.launch {
            when (val cleared = history.clear()) {
                is Outcome.Err -> effects.send(HistoryEffect.Message(cleared.error.message))

                is Outcome.Ok -> {
                    val failures = if (deleteFiles) {
                        cleared.value.mapNotNull { it.finalUri }.count { files.delete(it) is Outcome.Err }
                    } else {
                        0
                    }
                    effects.send(
                        HistoryEffect.Message(
                            if (failures ==
                                0
                            ) {
                                "History cleared"
                            } else {
                                "History cleared. $failures files couldn't be deleted."
                            },
                        ),
                    )
                }
            }
        }
    }

    private fun act(block: suspend () -> Unit) {
        actionsFor.value = null
        viewModelScope.launch { block() }
    }

    private suspend fun item(job: DownloadJob): HistoryItem {
        val failed = job.status == JobStatus.FAILED
        val uri = job.finalUri
        val missing = !failed && (uri == null || !files.exists(uri))
        return HistoryItem(
            id = job.id.value,
            title = job.title,
            meta = when {
                failed -> failedMeta(job)
                missing -> "File missing"
                else -> JobText.meta(job)
            },
            thumbnailUrl = job.thumbnailUrl,
            isAudio = job.mediaKind == MediaKind.AUDIO,
            failed = failed,
            missing = missing,
            uri = uri,
            mime = JobText.mime(job),
            sourceUrl = job.sourceUrl,
            day = DayKey.epochDay(job.finishedAt ?: job.createdAt, zone),
        )
    }

    /** "Download stopped at 38%" when progress is known (reference), else the error title. */
    private fun failedMeta(job: DownloadJob): String {
        val total = job.totalBytes
        return if (total != null && total > 0 && job.downloadedBytes > 0) {
            "Download stopped at ${(job.downloadedBytes * PERCENT / total).coerceIn(0, PERCENT)}%"
        } else {
            job.error?.title ?: "Download stopped"
        }
    }

    private fun withDays(page: PagingData<HistoryEntry.Row>): PagingData<HistoryEntry> {
        val today = DayKey.epochDay(clock.nowMillis(), zone)
        return page.insertSeparators { before: HistoryEntry?, after: HistoryEntry? ->
            val next = (after as? HistoryEntry.Row)?.item?.day ?: return@insertSeparators null
            val previous = (before as? HistoryEntry.Row)?.item?.day
            if (previous == next) null else HistoryEntry.Day(label(next, today))
        }
    }

    private fun label(day: Long, today: Long): String = when (DayKey.relative(day, today)) {
        DayKey.Relative.TODAY -> "Today"
        DayKey.Relative.YESTERDAY -> "Yesterday"
        DayKey.Relative.OLDER -> DayKey.date(day).format(dateFormat)
    }

    private companion object {
        const val FILTER_KEY = "filter"
        const val SEARCH_DEBOUNCE_MS = 250L
        const val STOP_TIMEOUT_MS = 5_000L
        const val PERCENT = 100L
    }
}
