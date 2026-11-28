package io.loadify.feature.get.options

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.loadify.core.algo.media.PresetEstimate
import io.loadify.core.algo.media.QualityLadder
import io.loadify.core.algo.media.QualityOption
import io.loadify.core.algo.progress.Formatters
import io.loadify.core.algo.select.RangeParser
import io.loadify.core.algo.url.UrlNormalizer
import io.loadify.core.algo.url.WebUrl
import io.loadify.core.data.repository.JobRepository
import io.loadify.core.data.settings.SettingsRepository
import io.loadify.core.download.DownloadManager
import io.loadify.core.download.JobText
import io.loadify.core.download.NetworkMonitor
import io.loadify.core.download.NetworkState
import io.loadify.core.download.ProbeRepository
import io.loadify.core.download.SaveLocationInfo
import io.loadify.core.download.SaveMode
import io.loadify.core.download.SavedFiles
import io.loadify.core.download.StorageLocations
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.AppDispatchers
import io.loadify.core.model.download.Destination
import io.loadify.core.model.download.DestinationType
import io.loadify.core.model.media.AudioFormat
import io.loadify.core.model.media.FormatSelection
import io.loadify.core.model.media.MediaKind
import io.loadify.core.model.media.PlaylistEntry
import io.loadify.core.model.media.ProbeResult
import io.loadify.core.model.media.QualityPreset
import io.loadify.core.model.media.SubtitleSelection
import io.loadify.core.model.settings.Settings
import io.loadify.core.ui.components.SaveChoice
import io.loadify.core.ui.components.SaveLocationUi
import io.loadify.feature.get.common.LinkLabels
import io.loadify.feature.get.navigation.OptionsRoute
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject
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

/**
 * Options for one probed item or a chosen set of playlist entries.
 *
 * State is the combination of four sources: what was probed ([Source]), what the user picked
 * ([Choice]), Settings and the network. Rendering is a pure function of them, so the button label
 * always matches the selection.
 */
@HiltViewModel
class OptionsViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val probes: ProbeRepository,
    private val manager: DownloadManager,
    private val locations: StorageLocations,
    private val settingsRepo: SettingsRepository,
    private val jobs: JobRepository,
    private val files: SavedFiles,
    network: NetworkMonitor,
    private val dispatchers: AppDispatchers,
) : ViewModel() {
    private val route = savedState.toRoute<OptionsRoute>()

    private sealed interface Source {
        val subtitleChoices: List<SubtitleChoice>

        data class Single(
            val probe: ProbeResult.Single,
            val ladder: QualityLadder,
            override val subtitleChoices: List<SubtitleChoice>,
        ) : Source

        data class Playlist(
            val probe: ProbeResult.Playlist,
            val entries: List<PlaylistEntry>,
            override val subtitleChoices: List<SubtitleChoice>,
        ) : Source
    }

    private data class Choice(
        val tab: MediaTab = MediaTab.VIDEO,
        val videoKey: String? = null,
        val audioKey: String? = null,
        val showMore: Boolean = false,
        val subtitlesOn: Boolean = false,
        val subtitleKeys: Set<String> = emptySet(),
        val embedSubtitles: Boolean = true,
    )

    private data class Extras(
        val loading: Boolean = true,
        val error: AppError? = null,
        val busy: Boolean = false,
        val sheet: SaveLocationInfo? = null,
        val alreadySaved: AlreadySaved? = null,
    )

    private val source = MutableStateFlow<Source?>(null)
    private val choice = MutableStateFlow(Choice())
    private val extras = MutableStateFlow(Extras())
    private val settings: StateFlow<Settings?> =
        settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val effects = Channel<OptionsEffect>(Channel.BUFFERED)
    val effect: Flow<OptionsEffect> = effects.receiveAsFlow()

    val state: StateFlow<OptionsUiState> =
        combine(source, choice, settings, network.state, extras) { src, c, s, net, x -> render(src, c, s, net, x) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), OptionsUiState())

    init {
        load()
    }

    // --- Selection ---

    fun onTab(tab: MediaTab) = choice.update { it.copy(tab = tab) }

    fun onSelect(key: String) = choice.update {
        if (it.tab == MediaTab.VIDEO) it.copy(videoKey = key) else it.copy(audioKey = key)
    }

    fun onToggleMore() = choice.update { it.copy(showMore = !it.showMore) }

    fun onToggleSubtitles() = choice.update { it.copy(subtitlesOn = !it.subtitlesOn) }

    fun onToggleSubtitle(key: String) = choice.update {
        it.copy(subtitleKeys = if (key in it.subtitleKeys) it.subtitleKeys - key else it.subtitleKeys + key)
    }

    fun onEmbedSubtitles(embed: Boolean) = choice.update { it.copy(embedSubtitles = embed) }

    fun onOpenSaved() {
        extras.value.alreadySaved?.let { effects.trySend(OptionsEffect.OpenFile(it.uri, it.mime)) }
    }

    fun onPlayPreview() {
        val single = source.value as? Source.Single ?: return
        single.probe.info.directPlayableUrl?.let { effects.trySend(OptionsEffect.PlayPreview(it)) }
    }

    // --- Save location ---

    fun onChangeLocation() {
        viewModelScope.launch { extras.update { it.copy(sheet = locations.info(currentKind())) } }
    }

    fun onDismissSheet() = extras.update { it.copy(sheet = null) }

    fun onSelectDefault() = changeLocation { locations.chooseDefault() }

    fun onSelectAsk() = changeLocation { locations.chooseAskEveryTime() }

    fun onChooseFolder() {
        effects.trySend(OptionsEffect.PickFolder(FolderPurpose.SETTING))
    }

    /** Result of the system folder picker; null when the user backed out. */
    fun onFolderPicked(treeUri: String?, purpose: FolderPurpose) {
        if (treeUri == null) return
        viewModelScope.launch {
            when (purpose) {
                FolderPurpose.SETTING -> when (val chosen = locations.chooseFolder(treeUri)) {
                    is Outcome.Ok -> extras.update { it.copy(sheet = null) }
                    is Outcome.Err -> effects.send(OptionsEffect.Message(chosen.error.message))
                }

                FolderPurpose.THIS_DOWNLOAD -> when (val adopted = locations.adopt(treeUri)) {
                    is Outcome.Ok -> enqueue(adopted.value)
                    is Outcome.Err -> effects.send(OptionsEffect.Message(adopted.error.message))
                }
            }
        }
    }

    // --- Download ---

    fun onDownload() {
        if (extras.value.busy || source.value == null) return
        if (settings.value?.askEveryTime == true) {
            effects.trySend(OptionsEffect.PickFolder(FolderPurpose.THIS_DOWNLOAD))
        } else {
            viewModelScope.launch { enqueue(null) }
        }
    }

    private suspend fun enqueue(destination: Destination?) {
        val src = source.value ?: return
        val s = settingsRepo.settings.first()
        extras.update { it.copy(busy = true) }
        val target = destination ?: locations.default()
        val valid = locations.validate(target)
        if (valid is Outcome.Err) {
            extras.update { it.copy(busy = false) }
            if (target is Destination.SafTree) {
                // The saved folder's grant is gone: show the sheet with "Choose again".
                extras.update { it.copy(sheet = locations.info(currentKind())) }
            } else {
                effects.send(OptionsEffect.Message(valid.error.message))
            }
            return
        }
        val c = choice.value
        val subtitles = if (c.subtitlesOn) {
            OptionRules.subtitleSelection(src.subtitleChoices, c.subtitleKeys, c.embedSubtitles)
        } else {
            null
        }
        val result: Outcome<Int, AppError> = when (src) {
            is Source.Single -> {
                val option = selectedOption(src, c) ?: return extras.update { it.copy(busy = false) }
                manager.enqueue(src.probe, OptionRules.selection(option, s, subtitles), destination).countOf { 1 }
            }

            is Source.Playlist -> {
                val preset = presetSelection(c, s, subtitles)
                manager.enqueuePlaylist(src.probe, src.entries, preset, destination).countOf { it.size }
            }
        }
        extras.update { it.copy(busy = false) }
        when (result) {
            is Outcome.Ok -> effects.send(OptionsEffect.Queued(result.value))
            is Outcome.Err -> effects.send(OptionsEffect.Message(result.error.message))
        }
    }

    // --- Loading ---

    private fun load() {
        viewModelScope.launch {
            val probe = probes.cached(route.probeKey) ?: reprobe() ?: return@launch
            val s = settingsRepo.settings.first()
            val preferred = OptionRules.preferredLanguages(s)
            val loaded = when (probe) {
                is ProbeResult.Single -> single(probe, s, preferred)
                is ProbeResult.Playlist -> playlist(probe, s, preferred)
            } ?: return@launch fail(AppError.NoFormats())
            source.value = loaded
            extras.update { it.copy(loading = false, error = null, alreadySaved = alreadySaved(probe)) }
        }
    }

    /**
     * Duplicate detection: the newest completed download of the same canonical link whose file
     * still exists. One indexed lookup plus one existence check; never blocks downloading again.
     */
    private suspend fun alreadySaved(probe: ProbeResult): AlreadySaved? {
        val key = UrlNormalizer.canonicalKey(probe.sourceUrl) ?: return null
        val previous = jobs.latestCompletedFor(key) ?: return null
        val uri = previous.finalUri?.takeIf { files.exists(it) } ?: return null
        val day = previous.finishedAt?.let {
            Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
        }
        val lead = listOfNotNull("You already saved this", day?.let { "on $it" }).joinToString(" ")
        return AlreadySaved(text = "$lead (${JobText.meta(previous)}).", uri = uri, mime = JobText.mime(previous))
    }

    /** The cache entry expired (10 min TTL): read the link again, transparently. */
    private suspend fun reprobe(): ProbeResult? {
        val url = WebUrl.parse(route.probeKey) ?: return null.also { fail(AppError.InvalidInput()) }
        return when (val result = probes.probe(url)) {
            is Outcome.Ok -> result.value
            is Outcome.Err -> null.also { fail(result.error) }
        }
    }

    private suspend fun single(probe: ProbeResult.Single, s: Settings, preferred: List<String>): Source? {
        val ladder =
            withContext(dispatchers.default) { QualityLadder.build(probe.info.formats, probe.info.durationSec) }
        val videoRows = ladder.video + ladder.moreVideo
        if (videoRows.isEmpty() && ladder.audio.isEmpty()) return null
        val choices = OptionRules.subtitleChoices(probe.info, preferred)
        val audioFirst = probe.preferAudio || s.defaultQuality == QualityPreset.AUDIO_ONLY
        choice.value = Choice(
            tab = if ((audioFirst || videoRows.isEmpty()) &&
                ladder.audio.isNotEmpty()
            ) {
                MediaTab.AUDIO
            } else {
                MediaTab.VIDEO
            },
            videoKey =
                ladder.video.getOrNull(ladder.defaultVideoIndex(s.defaultQuality))?.key ?: videoRows.firstOrNull()?.key,
            audioKey = (
                ladder.audio.firstOrNull { it.audioFormat == s.defaultAudioFormat }
                    ?: ladder.audio.firstOrNull()
                )?.key,
            subtitlesOn = s.subtitleLangs.isNotBlank() && choices.isNotEmpty(),
            subtitleKeys = OptionRules.defaultSubtitles(choices, preferred),
        )
        return Source.Single(probe, ladder, choices)
    }

    private fun playlist(probe: ProbeResult.Playlist, s: Settings, preferred: List<String>): Source? {
        val all = probe.info.entries
        val chosen = route.items?.let { items ->
            val bits = RangeParser.parse(items, all.maxOfOrNull { it.index } ?: 0).selection
            all.filter { bits[it.index - 1] }
        } ?: all
        if (chosen.isEmpty()) return null
        // Per-item tracks are unknown until download; offer the preferred languages, auto allowed.
        val choices = preferred.map {
            SubtitleChoice("p:$it", it, java.util.Locale.forLanguageTag(it).displayName, true)
        }
        val videoPreset = s.defaultQuality.takeIf { it != QualityPreset.AUDIO_ONLY } ?: QualityPreset.P1080
        choice.value = Choice(
            tab = if (s.defaultQuality == QualityPreset.AUDIO_ONLY) MediaTab.AUDIO else MediaTab.VIDEO,
            videoKey = PRESET + videoPreset.name,
            audioKey = AUDIO + s.defaultAudioFormat.name,
            subtitlesOn = s.subtitleLangs.isNotBlank(),
            subtitleKeys = choices.map { it.key }.toSet(),
        )
        return Source.Playlist(probe, chosen, choices)
    }

    private fun fail(error: AppError) = extras.update { it.copy(loading = false, error = error) }

    // --- Rendering (pure) ---

    private fun render(src: Source?, c: Choice, s: Settings?, net: NetworkState, x: Extras): OptionsUiState {
        if (src == null || s == null) return OptionsUiState(loading = x.loading, error = x.error)
        val kind = if (c.tab == MediaTab.AUDIO) MediaKind.AUDIO else MediaKind.VIDEO
        val base = OptionsUiState(
            loading = false,
            error = x.error,
            tab = c.tab,
            showMore = c.showMore,
            selectedKey = if (c.tab == MediaTab.VIDEO) c.videoKey else c.audioKey,
            subtitlesAvailable = src.subtitleChoices.isNotEmpty(),
            subtitlesOn = c.subtitlesOn,
            subtitles = src.subtitleChoices.map { SubtitleRow(it.key, it.label, it.key in c.subtitleKeys) }
                .toImmutableList(),
            embedSubtitles = c.embedSubtitles,
            canEmbedSubtitles = c.tab == MediaTab.VIDEO,
            saveTo = saveLabel(s, kind),
            busy = x.busy,
            sheet = x.sheet?.let(::sheetUi),
            alreadySaved = x.alreadySaved,
        )
        return when (src) {
            is Source.Single -> renderSingle(base, src, c, s, net)
            is Source.Playlist -> renderPlaylist(base, src, c, s, net)
        }
    }

    private fun renderSingle(
        base: OptionsUiState,
        src: Source.Single,
        c: Choice,
        s: Settings,
        net: NetworkState,
    ): OptionsUiState {
        val info = src.probe.info
        val ladder = src.ladder
        val selected = selectedOption(src, c)
        return base.copy(
            header = OptionsHeader(
                host = LinkLabels.short(src.probe.sourceUrl),
                title = info.title,
                meta = listOfNotNull(info.uploader, info.durationSec?.let(Formatters::duration)).joinToString(" · "),
                thumbnailUrl = info.thumbnailUrl,
                duration = info.durationSec?.let(Formatters::duration),
                previewUrl = info.directPlayableUrl,
            ),
            tabs = listOfNotNull(
                MediaTab.VIDEO.takeIf { ladder.video.isNotEmpty() || ladder.moreVideo.isNotEmpty() },
                MediaTab.AUDIO.takeIf { ladder.audio.isNotEmpty() },
            ).toImmutableList(),
            rows = (if (c.tab == MediaTab.VIDEO) ladder.video else ladder.audio).map(::row).toImmutableList(),
            moreRows = (
                if (c.tab ==
                    MediaTab.VIDEO
                ) {
                    ladder.moreVideo
                } else {
                    emptyList()
                }
                ).map { row(it, withDetail = true) }
                .toImmutableList(),
            buttonLabel = selected?.let {
                OptionRules.buttonLabel(it.label, it.sizeBytes, it.isEstimate)
            } ?: "Download",
            sizeUnknown = selected != null && selected.sizeBytes == null,
            dataHint = OptionRules.dataHint(net, s.wifiOnly, selected?.sizeBytes),
        )
    }

    private fun renderPlaylist(
        base: OptionsUiState,
        src: Source.Playlist,
        c: Choice,
        s: Settings,
        net: NetworkState,
    ): OptionsUiState {
        // Per-item formats are unknown for playlists: estimate from duration at the chosen preset.
        val preset = if (c.tab == MediaTab.AUDIO) {
            QualityPreset.AUDIO_ONLY
        } else {
            QualityPreset.entries.firstOrNull { PRESET + it.name == c.videoKey } ?: QualityPreset.BEST
        }
        val sizes = src.entries.map { it.sizeEstimateBytes ?: PresetEstimate.bytes(it.durationSec, preset) }
        val total = if (sizes.all { it != null }) sizes.sumOf { it ?: 0L } else null
        val rows = if (c.tab == MediaTab.VIDEO) {
            OptionRules.videoPresets.map {
                OptionRow(PRESET + it.name, it.label, s.defaultVideoContainer.label, "", null, null)
            }
        } else {
            OptionRules.audioPresets(s.defaultAudioFormat).map {
                OptionRow(AUDIO + it.name, it.label, "", "", null, null)
            }
        }
        val quality = rows.firstOrNull { it.key == base.selectedKey }?.label ?: ""
        val count = src.entries.size
        return base.copy(
            header = OptionsHeader(
                host = LinkLabels.short(src.probe.sourceUrl),
                title = src.probe.info.title,
                meta = listOfNotNull(src.probe.info.uploader, "$count ${if (count == 1) "item" else "items"}")
                    .joinToString(" · "),
                thumbnailUrl = src.entries.firstNotNullOfOrNull { it.thumbnailUrl },
                duration = null,
                previewUrl = null,
            ),
            tabs = MediaTab.entries.toImmutableList(),
            rows = rows.toImmutableList(),
            buttonLabel = OptionRules.buttonLabel(quality, total, estimate = true, count = count),
            sizeUnknown = total == null,
            dataHint = OptionRules.dataHint(net, s.wifiOnly, total),
        )
    }

    private fun row(option: QualityOption, withDetail: Boolean = false) = OptionRow(
        key = option.key,
        label = option.label,
        container = option.container.takeUnless { it.equals(option.label, ignoreCase = true) }.orEmpty(),
        size = OptionRules.rowSize(option.sizeBytes, option.isEstimate),
        badge = option.badge,
        detail = option.detail.takeIf { withDetail || option.kind == MediaKind.AUDIO },
    )

    private fun selectedOption(src: Source.Single, c: Choice): QualityOption? = if (c.tab == MediaTab.VIDEO) {
        (src.ladder.video + src.ladder.moreVideo).firstOrNull { it.key == c.videoKey }
    } else {
        src.ladder.audio.firstOrNull { it.key == c.audioKey }
    }

    private fun presetSelection(c: Choice, s: Settings, subtitles: SubtitleSelection?): FormatSelection =
        if (c.tab == MediaTab.AUDIO) {
            val format = AudioFormat.entries.firstOrNull { AUDIO + it.name == c.audioKey } ?: s.defaultAudioFormat
            OptionRules.audioPresetSelection(format, s, subtitles)
        } else {
            val preset = QualityPreset.entries.firstOrNull { PRESET + it.name == c.videoKey } ?: QualityPreset.BEST
            OptionRules.presetSelection(preset, s, subtitles)
        }

    private fun saveLabel(s: Settings, kind: MediaKind): String {
        val folder = s.saveLocationUri
        return when {
            s.askEveryTime -> "Ask every time"

            s.saveLocationType == DestinationType.SAF_TREE && folder != null ->
                locations.label(Destination.SafTree(folder), kind)

            else -> locations.label(Destination.MediaStoreDefault, kind)
        }
    }

    private fun sheetUi(info: SaveLocationInfo) = SaveLocationUi(
        selected = when (info.mode) {
            SaveMode.DEFAULT -> SaveChoice.DEFAULT
            SaveMode.FOLDER -> SaveChoice.FOLDER
            SaveMode.ASK -> SaveChoice.ASK
        },
        defaultLabel = info.defaultLabel,
        folderLabel = info.folderLabel,
        freeSpace = info.freeBytes?.let { "${Formatters.bytes(it)} free" },
        folderError = info.folderProblem?.let {
            "Loadify lost access to this folder. Choose it again or pick another."
        },
    )

    private fun currentKind(): MediaKind = if (choice.value.tab == MediaTab.AUDIO) MediaKind.AUDIO else MediaKind.VIDEO

    private fun changeLocation(block: suspend () -> Outcome<Unit, AppError>) {
        viewModelScope.launch {
            when (val result = block()) {
                is Outcome.Ok -> extras.update { it.copy(sheet = null) }
                is Outcome.Err -> effects.send(OptionsEffect.Message(result.error.message))
            }
        }
    }

    private inline fun <T> Outcome<T, AppError>.countOf(count: (T) -> Int): Outcome<Int, AppError> = when (this) {
        is Outcome.Ok -> Outcome.Ok(count(value))
        is Outcome.Err -> this
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val PRESET = "p:"
        const val AUDIO = "a:"
    }
}
