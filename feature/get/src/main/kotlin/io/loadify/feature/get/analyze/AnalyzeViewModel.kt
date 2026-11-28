package io.loadify.feature.get.analyze

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.loadify.core.algo.media.QualityLadder
import io.loadify.core.algo.url.Redactor
import io.loadify.core.algo.url.WebUrl
import io.loadify.core.download.EngineRepository
import io.loadify.core.download.ProbeRepository
import io.loadify.core.download.ProbeStep
import io.loadify.core.model.AppError
import io.loadify.core.model.ErrorAction
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.AppDispatchers
import io.loadify.core.model.media.ProbeResult
import io.loadify.feature.get.common.LinkLabels
import io.loadify.feature.get.navigation.AnalyzeRoute
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Where Analyzing is: the probe, then the preview, then size estimates. */
enum class AnalyzePhase { PROBING, PREVIEW, ESTIMATING, DONE }

/**
 * @property headline serif line narrating the resolver, e.g. "Trying another way…".
 * @property error set when the probe failed; replaces the steps with an error banner.
 * @property errorDetails redacted text for "Copy details".
 */
@Immutable
data class AnalyzeUiState(
    val linkLabel: String,
    val phase: AnalyzePhase = AnalyzePhase.PROBING,
    val headline: String = READING,
    val error: AppError? = null,
    val errorDetails: String? = null,
) {
    companion object {
        const val READING = "Reading the page…"
    }
}

sealed interface AnalyzeEffect {
    data class Options(val probeKey: String) : AnalyzeEffect

    data class Playlist(val probeKey: String) : AnalyzeEffect

    data object OpenSettings : AnalyzeEffect

    data object Close : AnalyzeEffect
}

/**
 * Runs the probe for one link. The probe is owned by this ViewModel: Cancel, Back or
 * leaving the screen cancels it, which kills the engine process.
 */
@HiltViewModel
class AnalyzeViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val probes: ProbeRepository,
    private val engine: EngineRepository,
    private val preview: PreviewLoader,
    private val dispatchers: AppDispatchers,
) : ViewModel() {
    private val rawUrl = savedState.toRoute<AnalyzeRoute>().url
    private val url: WebUrl? = WebUrl.parse(rawUrl)

    private val mutableState = MutableStateFlow(AnalyzeUiState(linkLabel = LinkLabels.short(rawUrl)))
    val state: StateFlow<AnalyzeUiState> = mutableState.asStateFlow()

    private val effects = Channel<AnalyzeEffect>(Channel.BUFFERED)
    val effect: Flow<AnalyzeEffect> = effects.receiveAsFlow()

    private var work: Job? = null

    init {
        analyze()
    }

    fun onCancel() {
        work?.cancel()
        effects.trySend(AnalyzeEffect.Close)
    }

    /** The error banner's suggested action. */
    fun onErrorAction() {
        when (mutableState.value.error?.action) {
            ErrorAction.UpdateEngine -> updateEngineThenRetry()
            ErrorAction.OpenSettings -> effects.trySend(AnalyzeEffect.OpenSettings)
            else -> analyze()
        }
    }

    private fun analyze() {
        work?.cancel()
        mutableState.update { it.copy(phase = AnalyzePhase.PROBING, headline = AnalyzeUiState.READING, error = null) }
        work = viewModelScope.launch {
            val target = url ?: return@launch fail(AppError.InvalidInput())
            val result = probes.probe(target) { step -> mutableState.update { it.copy(headline = headlineFor(step)) } }
            when (result) {
                is Outcome.Err -> fail(result.error)
                is Outcome.Ok -> finish(result.value, probes.keyFor(target))
            }
        }
    }

    private fun updateEngineThenRetry() {
        work?.cancel()
        mutableState.update { it.copy(phase = AnalyzePhase.PROBING, headline = UPDATING, error = null) }
        work = viewModelScope.launch {
            when (val updated = engine.update()) {
                is Outcome.Err -> fail(updated.error)
                is Outcome.Ok -> analyze()
            }
        }
    }

    private suspend fun finish(result: ProbeResult, key: String) {
        mutableState.update { it.copy(phase = AnalyzePhase.PREVIEW) }
        thumbnailOf(result)?.let { thumb ->
            // A slow image host must not hold up Options; the thumbnail then loads there.
            withTimeoutOrNull(PREVIEW_TIMEOUT_MS) { preview.prefetch(thumb) }
        }
        mutableState.update { it.copy(phase = AnalyzePhase.ESTIMATING) }
        if (!hasSomethingToDownload(result)) return fail(AppError.NoFormats())
        mutableState.update { it.copy(phase = AnalyzePhase.DONE) }
        effects.send(
            when (result) {
                is ProbeResult.Single -> AnalyzeEffect.Options(key)
                is ProbeResult.Playlist -> AnalyzeEffect.Playlist(key)
            },
        )
    }

    private suspend fun hasSomethingToDownload(result: ProbeResult): Boolean = when (result) {
        is ProbeResult.Playlist -> result.info.entries.isNotEmpty()

        is ProbeResult.Single -> withContext(dispatchers.default) {
            val ladder = QualityLadder.build(result.info.formats, result.info.durationSec)
            ladder.video.isNotEmpty() || ladder.audio.isNotEmpty()
        }
    }

    private fun fail(error: AppError) {
        mutableState.update {
            it.copy(error = error, errorDetails = detailsOf(error))
        }
    }

    private fun detailsOf(error: AppError): String = buildString {
        append(error.code.name)
        append(" · ")
        append(Redactor.redactUrl(rawUrl))
        error.detail?.let { append('\n').append(Redactor.redactText(it)) }
    }

    private fun thumbnailOf(result: ProbeResult): String? = when (result) {
        is ProbeResult.Single -> result.info.thumbnailUrl
        is ProbeResult.Playlist -> result.info.entries.firstNotNullOfOrNull { it.thumbnailUrl }
    }

    private companion object {
        const val PREVIEW_TIMEOUT_MS = 3_000L
        const val UPDATING = "Updating the engine…"

        fun headlineFor(step: ProbeStep): String = when (step) {
            ProbeStep.PREPARING_ENGINE -> "Preparing engine…"
            ProbeStep.FOLLOWING_LINK -> "Following the link…"
            ProbeStep.READING_PAGE -> AnalyzeUiState.READING
            ProbeStep.TRYING_ANOTHER_METHOD -> "Trying another way…"
            ProbeStep.UPDATING_ENGINE -> UPDATING
            ProbeStep.CHECKING_DIRECT_FILE -> "Checking the file…"
            ProbeStep.SEARCHING_PAGE -> "Searching the page…"
        }
    }
}
