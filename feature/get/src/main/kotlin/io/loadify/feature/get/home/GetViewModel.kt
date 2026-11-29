package io.loadify.feature.get.home

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.SavedStateHandleSaveableApi
import androidx.lifecycle.viewmodel.compose.saveable
import dagger.hilt.android.lifecycle.HiltViewModel
import io.loadify.core.algo.url.UrlExtractor
import io.loadify.core.algo.url.UrlNormalizer
import io.loadify.core.algo.url.WebUrl
import io.loadify.core.data.repository.HistoryRepository
import io.loadify.core.download.JobText
import io.loadify.core.model.common.AppDispatchers
import io.loadify.core.model.download.DownloadJob
import io.loadify.core.model.media.MediaKind
import io.loadify.feature.get.common.LinkLabels
import javax.inject.Inject
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/**
 * Get screen logic.
 *
 * The field text lives in [input] (saved across process death). Links are re-extracted off the
 * main thread whenever the text changes (O(L) per change, latest wins). The clipboard is read only
 * when the screen tells us it is in the foreground ([onForeground]) or the user taps Paste.
 */
@OptIn(SavedStateHandleSaveableApi::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class GetViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val clipboard: ClipboardSource,
    history: HistoryRepository,
    dispatchers: AppDispatchers,
) : ViewModel() {

    val input: TextFieldState by savedState.saveable(saver = TextFieldState.Saver) { TextFieldState() }

    private data class Parsed(val text: String, val links: List<WebUrl>)

    private val parsed: StateFlow<Parsed> = snapshotFlow { input.text.toString() }
        .mapLatest { Parsed(it, UrlExtractor.extract(it)) }
        .flowOn(dispatchers.default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, Parsed("", emptyList()))

    /** Text that was rejected; the error shows while the field still holds exactly this text. */
    private val rejected = MutableStateFlow<String?>(null)
    private val clip = MutableStateFlow<WebUrl?>(null)

    private val recent: Flow<List<RecentItem>> = history.recentCompleted(RECENT_COUNT)
        .map { jobs -> jobs.mapNotNull(::recentItem) }

    private val effects = Channel<GetEffect>(Channel.BUFFERED)
    val effect: Flow<GetEffect> = effects.receiveAsFlow()

    val state: StateFlow<GetUiState> = combine(parsed, rejected, clip, recent) { p, bad, c, items ->
        GetUiState(
            linkCount = p.links.size,
            showInvalid = bad != null && bad == p.text && p.links.isEmpty(),
            clipboardLink = c?.takeIf { suggestable(it, p.links) }?.let(LinkLabels::short),
            recent = items.toImmutableList(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), GetUiState())

    /** The Get screen is resumed and its window focused: refresh the clipboard suggestion. */
    fun onForeground() {
        clip.value = clipboard.readText(explicit = false)?.let { UrlExtractor.extract(it).firstOrNull() }
    }

    fun onPaste() {
        val text = clipboard.readText(explicit = true) ?: return
        input.setTextAndPlaceCursorAtEnd(text)
        // Pasted garbage is flagged at once (`javascript:alert(1)` shows the error).
        if (UrlExtractor.extract(text).isEmpty()) rejected.value = text
    }

    fun onUseClipboard() {
        val link = clip.value ?: return
        savedState[DISMISSED_KEY] = UrlNormalizer.canonicalKey(link)
        clip.update { null }
        input.setTextAndPlaceCursorAtEnd(link.toUrlString())
        // "Use this link" is the whole instruction: start reading it without a second tap on Go.
        onAnalyze()
    }

    fun onAnalyze() {
        // Go on an empty field is not a mistake worth an error message (manual test M02).
        if (input.text.isBlank()) return
        val current = parsed.value
        // The parsed value may lag one keystroke behind; never act on a stale parse.
        val links = if (current.text ==
            input.text.toString()
        ) {
            current.links
        } else {
            UrlExtractor.extract(input.text.toString())
        }
        when (links.size) {
            0 -> rejected.value = input.text.toString()
            1 -> effects.trySend(GetEffect.Analyze(links.single().toUrlString()))
            else -> effects.trySend(GetEffect.Batch(links.map(WebUrl::toUrlString)))
        }
    }

    fun onOpenRecent(item: RecentItem) {
        effects.trySend(GetEffect.OpenFile(item.uri, item.mime))
    }

    private fun suggestable(link: WebUrl, inField: List<WebUrl>): Boolean {
        val key = UrlNormalizer.canonicalKey(link)
        return key != savedState.get<String>(DISMISSED_KEY) && inField.none { UrlNormalizer.canonicalKey(it) == key }
    }

    private fun recentItem(job: DownloadJob): RecentItem? {
        val uri = job.finalUri ?: return null
        return RecentItem(
            id = job.id.value,
            title = job.title,
            meta = JobText.meta(job),
            thumbnailUrl = job.thumbnailUrl,
            isAudio = job.mediaKind == MediaKind.AUDIO,
            uri = uri,
            mime = JobText.mime(job),
        )
    }

    private companion object {
        const val RECENT_COUNT = 3
        const val STOP_TIMEOUT_MS = 5_000L
        const val DISMISSED_KEY = "clip_dismissed"
    }
}
