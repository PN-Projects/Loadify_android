package io.loadify.feature.get.batch

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.loadify.core.algo.url.WebUrl
import io.loadify.core.data.settings.SettingsRepository
import io.loadify.core.download.DownloadManager
import io.loadify.core.download.ProbeRepository
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.flatMap
import io.loadify.core.model.media.FormatSelection
import io.loadify.core.model.media.ProbeResult
import io.loadify.core.model.media.QualityPreset
import io.loadify.core.model.settings.Settings
import io.loadify.feature.get.common.LinkLabels
import io.loadify.feature.get.navigation.BatchRoute
import io.loadify.feature.get.options.OptionRules
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

enum class LinkStatus { WAITING, READING, QUEUED, FAILED }

@Immutable
data class BatchRow(
    val url: String,
    val label: String,
    val status: LinkStatus = LinkStatus.WAITING,
    val detail: String? = null,
)

@Immutable
data class BatchUiState(
    val rows: ImmutableList<BatchRow> = persistentListOf(),
    val preset: QualityPreset = QualityPreset.P1080,
    val running: Boolean = false,
    val finished: Boolean = false,
    val queued: Int = 0,
)

sealed interface BatchEffect {
    data class Queued(val count: Int) : BatchEffect
}

/**
 * Batch review: every pasted link with a shared quality preset; "Queue all" reads each
 * link and queues it. At most [PARALLEL_PROBES] links are read at once: each probe runs a Python
 * process, and the device should stay responsive. Rows show their own outcome, so one bad link
 * never blocks the others.
 */
@HiltViewModel
class BatchViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val probes: ProbeRepository,
    private val manager: DownloadManager,
    private val settingsRepo: SettingsRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow(
        BatchUiState(
            rows = savedState.toRoute<BatchRoute>().urls.map {
                BatchRow(it, LinkLabels.short(it))
            }.toImmutableList(),
        ),
    )
    val state: StateFlow<BatchUiState> = mutableState.asStateFlow()

    private val effects = Channel<BatchEffect>(Channel.BUFFERED)
    val effect: Flow<BatchEffect> = effects.receiveAsFlow()

    init {
        viewModelScope.launch {
            val preset = settingsRepo.settings.first().defaultQuality
            mutableState.update { if (it.running) it else it.copy(preset = preset) }
        }
    }

    fun onPreset(preset: QualityPreset) = mutableState.update { if (it.running) it else it.copy(preset = preset) }

    fun onRemove(url: String) = mutableState.update { s ->
        if (s.running) s else s.copy(rows = s.rows.filterNot { it.url == url }.toImmutableList())
    }

    fun onQueueAll() {
        val start = mutableState.value
        if (start.running || start.rows.isEmpty()) return
        mutableState.update { it.copy(running = true, finished = false) }
        viewModelScope.launch {
            val settings = settingsRepo.settings.first()
            val gate = Semaphore(PARALLEL_PROBES)
            val pending = start.rows.filter { it.status != LinkStatus.QUEUED }
            val counts = pending.map { row ->
                async { gate.withPermit { queue(row.url, start.preset, settings) } }
            }.awaitAll()
            val total = mutableState.value.queued + counts.sum()
            mutableState.update { it.copy(running = false, finished = true, queued = total) }
            // All good: go straight to Active. Otherwise stay, so failures can be read.
            if (mutableState.value.rows.none { it.status == LinkStatus.FAILED }) effects.send(BatchEffect.Queued(total))
        }
    }

    fun onOpenActive() {
        effects.trySend(BatchEffect.Queued(mutableState.value.queued))
    }

    /** Reads and queues one link; returns how many jobs it added. */
    private suspend fun queue(url: String, preset: QualityPreset, settings: Settings): Int {
        setStatus(url, LinkStatus.READING, null)
        val parsed = WebUrl.parse(url) ?: return fail(url, AppError.InvalidInput())
        val selection = selectionFor(preset, settings)
        val result: Outcome<Int, AppError> = probes.probe(parsed).flatMap { probe ->
            when (probe) {
                is ProbeResult.Single -> manager.enqueue(probe, selection).flatMap { Outcome.Ok(1) }

                is ProbeResult.Playlist ->
                    manager.enqueuePlaylist(probe, probe.info.entries, selection).flatMap { Outcome.Ok(it.size) }
            }
        }
        return when (result) {
            is Outcome.Ok -> result.value.also { n ->
                setStatus(url, LinkStatus.QUEUED, if (n > 1) "$n items" else null)
            }

            is Outcome.Err -> fail(url, result.error)
        }
    }

    private fun selectionFor(preset: QualityPreset, settings: Settings): FormatSelection =
        if (preset == QualityPreset.AUDIO_ONLY) {
            OptionRules.audioPresetSelection(settings.defaultAudioFormat, settings, null)
        } else {
            OptionRules.presetSelection(preset, settings, null)
        }

    private fun fail(url: String, error: AppError): Int {
        setStatus(url, LinkStatus.FAILED, error.title)
        return 0
    }

    private fun setStatus(url: String, status: LinkStatus, detail: String?) = mutableState.update { s ->
        s.copy(
            rows = s.rows.map {
                if (it.url ==
                    url
                ) {
                    it.copy(status = status, detail = detail)
                } else {
                    it
                }
            }.toImmutableList(),
        )
    }

    private companion object {
        const val PARALLEL_PROBES = 2
    }
}
