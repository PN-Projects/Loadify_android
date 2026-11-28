package io.loadify.feature.get.playlist

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.SavedStateHandleSaveableApi
import androidx.lifecycle.viewmodel.compose.saveable
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.loadify.core.algo.media.PresetEstimate
import io.loadify.core.algo.progress.Formatters
import io.loadify.core.algo.select.RangeParser
import io.loadify.core.algo.storage.FitToSpace
import io.loadify.core.algo.url.WebUrl
import io.loadify.core.data.settings.SettingsRepository
import io.loadify.core.download.ProbeRepository
import io.loadify.core.download.StorageLocations
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.AppDispatchers
import io.loadify.core.model.media.PlaylistEntry
import io.loadify.core.model.media.ProbeResult
import io.loadify.core.model.media.QualityPreset
import io.loadify.feature.get.common.LinkLabels
import io.loadify.feature.get.navigation.PlaylistRoute
import java.util.BitSet
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A read-only view of the selection for rendering; copies, so the UI never sees a mutation. */
@Immutable
class Selection(private val bits: BitSet) {
    val count: Int = bits.cardinality()

    /** [index] is the entry's 1-based position. */
    operator fun contains(index: Int): Boolean = index >= 1 && bits[index - 1]

    override fun equals(other: Any?): Boolean = other is Selection && other.bits == bits

    override fun hashCode(): Int = bits.hashCode()
}

@Immutable
data class PlaylistRow(val index: Int, val title: String, val meta: String, val thumbnailUrl: String?)

/** Result of "Fit to free space": shown in a sheet before it replaces the selection. */
@Immutable
data class FitProposal(val summary: String, val note: String?, val indices: ImmutableList<Int>)

@Immutable
data class PlaylistUiState(
    val loading: Boolean = true,
    val error: AppError? = null,
    val host: String = "",
    val title: String = "",
    val subtitle: String = "",
    val rows: ImmutableList<PlaylistRow> = persistentListOf(),
    val selection: Selection = Selection(BitSet()),
    val rangeError: String? = null,
    val fit: FitProposal? = null,
)

sealed interface PlaylistEffect {
    data class Continue(val probeKey: String, val items: String) : PlaylistEffect

    data class Message(val text: String) : PlaylistEffect
}

/**
 * Playlist picker. The selection is a [BitSet]: the range
 * field and the checkboxes edit the same set. Typing parses the field into the set; ticking a box
 * rewrites the field with [RangeParser.format], whose output parses back to the same set, so the
 * two never disagree and never loop.
 */
@OptIn(SavedStateHandleSaveableApi::class)
@HiltViewModel
class PlaylistViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val probes: ProbeRepository,
    private val locations: StorageLocations,
    private val settings: SettingsRepository,
    private val dispatchers: AppDispatchers,
) : ViewModel() {
    private val probeKey = savedState.toRoute<PlaylistRoute>().probeKey

    val range: TextFieldState by savedState.saveable(saver = TextFieldState.Saver) { TextFieldState() }

    private val entries = MutableStateFlow<List<PlaylistEntry>?>(null)
    private val header = MutableStateFlow(Triple("", "", ""))
    private val bits = MutableStateFlow(Selection(BitSet()))
    private val rangeError = MutableStateFlow<String?>(null)
    private val fit = MutableStateFlow<FitProposal?>(null)
    private val error = MutableStateFlow<AppError?>(null)
    private var working = BitSet()

    /** The default quality decides the estimate for entries the site gave no size for. */
    private var preset = QualityPreset.P1080

    private val effects = Channel<PlaylistEffect>(Channel.BUFFERED)
    val effect: Flow<PlaylistEffect> = effects.receiveAsFlow()

    val state: StateFlow<PlaylistUiState> = combine(entries, header, bits, rangeError, combine(fit, error, ::Pair)) {
            list,
            h,
            sel,
            rErr,
            (proposal, err),
        ->
        PlaylistUiState(
            loading = list == null && err == null,
            error = err,
            host = h.first,
            title = h.second,
            subtitle = h.third,
            rows = list.orEmpty().map(::row).toImmutableList(),
            selection = sel,
            rangeError = rErr,
            fit = proposal,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), PlaylistUiState())

    init {
        viewModelScope.launch { load() }
        viewModelScope.launch {
            snapshotFlow { range.text.toString() }.collect { text -> onRangeTyped(text) }
        }
    }

    fun onToggle(index: Int, checked: Boolean) {
        val n = size()
        if (index !in 1..n) return
        working = (working.clone() as BitSet).apply { set(index - 1, checked) }
        publish(rewriteField = true)
    }

    fun onSelectAll() {
        working = BitSet().apply { set(0, size()) }
        publish(rewriteField = true)
    }

    fun onSelectNone() {
        working = BitSet()
        publish(rewriteField = true)
    }

    /** Knapsack over the estimated sizes: most items that fit the free space. */
    fun onFitToSpace() {
        val list = entries.value ?: return
        viewModelScope.launch {
            val free = locations.freeBytes(locations.default())
                ?: return@launch effects.send(PlaylistEffect.Message("This folder doesn't report its free space."))
            val sized = list.mapNotNull { entry -> sizeOf(entry)?.takeIf { it > 0 }?.let { entry.index to it } }
            val result = withContext(dispatchers.default) {
                FitToSpace.fit(sized.map { (_, bytes) -> FitToSpace.Item(bytes) }, FitToSpace.capacityFor(free))
            }
            val unknown = list.size - sized.size
            fit.value = FitProposal(
                summary = "Fits ${result.chosen.size} of ${list.size} · " +
                    "${Formatters.bytes(result.totalBytes)} of ${Formatters.bytes(free)} free",
                note = when {
                    unknown > 0 && sized.isEmpty() -> "None of these items has a duration to estimate a size from."
                    unknown > 0 -> "$unknown without a size estimate ${if (unknown == 1) "was" else "were"} left out."
                    result.approximate -> "Large playlist: a close, not exact, fit."
                    else -> null
                },
                indices = result.chosen.map { i -> sized[i].let { (index, _) -> index } }.toImmutableList(),
            )
        }
    }

    fun onApplyFit() {
        val proposal = fit.value ?: return
        working = BitSet().apply { proposal.indices.forEach { set(it - 1) } }
        fit.value = null
        publish(rewriteField = true)
    }

    fun onDismissFit() {
        fit.value = null
    }

    fun onContinue() {
        if (working.isEmpty) return
        effects.trySend(PlaylistEffect.Continue(probeKey, RangeParser.format(working)))
    }

    private fun onRangeTyped(text: String) {
        val n = size()
        if (n == 0) return
        val parsed = RangeParser.parse(text, n)
        rangeError.value = parsed.errors.takeIf { it.isNotEmpty() }
            ?.joinToString(prefix = "Not understood: ") { it.token }
        // An empty field means "no filter typed", not "select nothing": keep the ticks.
        if (text.isBlank() || parsed.selection == working) return
        working = parsed.selection
        publish(rewriteField = false)
    }

    private fun publish(rewriteField: Boolean) {
        bits.value = Selection(working.clone() as BitSet)
        if (rewriteField) {
            rangeError.value = null
            range.setTextAndPlaceCursorAtEnd(RangeParser.format(working))
        }
    }

    private suspend fun load() {
        val probe = probes.cached(probeKey) ?: reprobe() ?: return
        val playlist = probe as? ProbeResult.Playlist ?: return error.update { AppError.NoFormats() }
        val list = playlist.info.entries
        preset = settings.settings.first().defaultQuality
        val known = list.mapNotNull(::sizeOf)
        val size = if (known.isEmpty()) null else "~" + Formatters.bytes(known.sum())
        val noun = if (list.size == 1) "item" else "items"
        header.value = Triple(
            LinkLabels.short(playlist.sourceUrl),
            playlist.info.title,
            listOfNotNull("${list.size} $noun", size).joinToString(" · "),
        )
        entries.value = list
        // Everything ticked to start: the usual intent is "the whole playlist".
        working = BitSet().apply { list.forEach { set(it.index - 1) } }
        publish(rewriteField = false)
    }

    private suspend fun reprobe(): ProbeResult? {
        val url = WebUrl.parse(probeKey) ?: return null.also { error.value = AppError.InvalidInput() }
        return when (val result = probes.probe(url)) {
            is Outcome.Ok -> result.value
            is Outcome.Err -> null.also { error.value = result.error }
        }
    }

    /** The site's size when it gave one, else duration × typical bitrate for [preset]. */
    private fun sizeOf(entry: PlaylistEntry): Long? =
        entry.sizeEstimateBytes ?: PresetEstimate.bytes(entry.durationSec, preset)

    private fun size(): Int = entries.value?.maxOfOrNull { it.index } ?: 0

    private fun row(entry: PlaylistEntry) = PlaylistRow(
        index = entry.index,
        title = entry.title,
        meta = listOfNotNull(
            entry.durationSec?.let(Formatters::duration),
            sizeOf(entry)?.let { "~" + Formatters.bytes(it) },
        ).joinToString(" · ").ifEmpty { "#${entry.index}" },
        thumbnailUrl = entry.thumbnailUrl,
    )

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
