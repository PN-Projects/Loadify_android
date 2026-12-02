package io.loadify.feature.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.loadify.core.algo.progress.Formatters
import io.loadify.core.data.logging.LogExporter
import io.loadify.core.data.settings.SettingsRepository
import io.loadify.core.download.EngineRepository
import io.loadify.core.download.SaveLocationInfo
import io.loadify.core.download.SaveMode
import io.loadify.core.download.StorageLocations
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.AppBuildInfo
import io.loadify.core.model.download.Destination
import io.loadify.core.model.download.DestinationType
import io.loadify.core.model.media.AudioFormat
import io.loadify.core.model.media.QualityPreset
import io.loadify.core.model.media.VideoContainer
import io.loadify.core.model.settings.EngineChannel
import io.loadify.core.model.settings.FilenameTemplate
import io.loadify.core.model.settings.Settings
import io.loadify.core.ui.components.SaveChoice
import io.loadify.core.ui.components.SaveLocationUi
import io.loadify.core.update.AppUpdates
import io.loadify.core.update.UpdateState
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
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The radio pickers Settings opens. */
enum class PickerKind { FILE_NAME, QUALITY, FORMAT, PARALLEL, SPEED, CHANNEL }

@Immutable
data class PickerOption(val key: String, val label: String)

@Immutable
data class PickerSection(val title: String?, val options: ImmutableList<PickerOption>, val selected: String)

@Immutable
data class Picker(val kind: PickerKind, val title: String, val sections: ImmutableList<PickerSection>)

/** On/off settings. */
enum class Toggle {
    ASK_EVERY_TIME,
    EMBED_METADATA,
    WIFI_ONLY,
    TURBO,
    AUTO_RESUME,
    ENGINE_AUTO_CHECK,
    APP_UPDATE_AUTO_CHECK,
}

/** Free-text settings edited in a sheet. */
enum class TextKind { SUBTITLE_LANGS, EXTRACTOR_ARGS }

@Immutable
data class TextEdit(val kind: TextKind, val title: String, val hint: String, val value: String)

/** The "Check for updates" row: its value and subtitle for the update pipeline's state. */
@Immutable
data class AppUpdateRow(val value: String = "Check", val subtitle: String = "")

@Immutable
data class SettingsUiState(
    val settings: Settings = Settings(),
    val saveTo: String = "",
    val engineVersion: String? = null,
    val engineBusy: Boolean = false,
    val picker: Picker? = null,
    val textEdit: TextEdit? = null,
    val saveSheet: SaveLocationUi? = null,
    val appUpdate: AppUpdateRow = AppUpdateRow(),
)

sealed interface SettingsEffect {
    data class Message(val text: String) : SettingsEffect

    data object PickFolder : SettingsEffect
}

/**
 * Settings. Every change goes through [SettingsRepository.update], which
 * validates and stores atomically; the save location goes through [StorageLocations] so folder
 * grants are taken and given back in one place.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repo: SettingsRepository,
    private val locations: StorageLocations,
    private val engine: EngineRepository,
    private val logs: LogExporter,
    private val updates: AppUpdates,
    private val build: AppBuildInfo,
) : ViewModel() {
    private data class Local(
        val engineVersion: String? = null,
        val engineBusy: Boolean = false,
        val picker: Picker? = null,
        val textEdit: TextEdit? = null,
        val saveSheet: SaveLocationInfo? = null,
    )

    private val local = MutableStateFlow(Local())
    private val effects = Channel<SettingsEffect>(Channel.BUFFERED)
    val effect: Flow<SettingsEffect> = effects.receiveAsFlow()

    /** True from a tap on "Check for updates" until its answer, so only that check gets a message. */
    private var awaitingCheck = false

    val state: StateFlow<SettingsUiState> = combine(repo.settings, local, updates.state) { s, l, u ->
        SettingsUiState(
            settings = s,
            saveTo = saveLabel(s),
            engineVersion = l.engineVersion,
            engineBusy = l.engineBusy,
            picker = l.picker,
            textEdit = l.textEdit,
            saveSheet = l.saveSheet?.let(::sheetUi),
            appUpdate = appUpdateRow(u, build.versionName),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SettingsUiState())

    init {
        viewModelScope.launch { local.update { it.copy(engineVersion = engine.version()) } }
        viewModelScope.launch { updates.state.collect(::onUpdateState) }
    }

    // --- Toggles ---

    fun onToggle(toggle: Toggle, on: Boolean) {
        if (toggle == Toggle.ASK_EVERY_TIME) {
            // Through the shared policy, so the saved folder is kept as the picker's start point.
            launch { if (on) locations.chooseAskEveryTime() else repo.update { it.copy(askEveryTime = false) }.unit() }
            return
        }
        save { s ->
            when (toggle) {
                Toggle.EMBED_METADATA -> s.copy(embedMetadata = on)
                Toggle.WIFI_ONLY -> s.copy(wifiOnly = on)
                Toggle.TURBO -> s.copy(turboAria2c = on)
                Toggle.AUTO_RESUME -> s.copy(autoResume = on)
                Toggle.ENGINE_AUTO_CHECK -> s.copy(engineAutoCheck = on)
                Toggle.APP_UPDATE_AUTO_CHECK -> s.copy(appUpdateAutoCheck = on)
                Toggle.ASK_EVERY_TIME -> s
            }
        }
    }

    // --- Pickers ---

    fun onOpenPicker(kind: PickerKind) {
        local.update { it.copy(picker = SettingsPickers.pickerFor(kind, state.value.settings)) }
    }

    fun onClosePicker() = local.update { it.copy(picker = null) }

    fun onPick(kind: PickerKind, section: Int, key: String) {
        viewModelScope.launch {
            val result = repo.update { s ->
                when (kind) {
                    PickerKind.FILE_NAME -> s.copy(filenameTemplate = FilenameTemplate.valueOf(key))

                    PickerKind.QUALITY -> s.copy(defaultQuality = QualityPreset.valueOf(key))

                    PickerKind.FORMAT -> if (section == 0) {
                        s.copy(defaultVideoContainer = VideoContainer.valueOf(key))
                    } else {
                        s.copy(defaultAudioFormat = AudioFormat.valueOf(key))
                    }

                    PickerKind.PARALLEL -> s.copy(maxParallel = key.toInt())

                    PickerKind.SPEED -> s.copy(speedLimitKbps = key.toInt())

                    PickerKind.CHANNEL -> s.copy(engineChannel = EngineChannel.valueOf(key))
                }
            }
            when (result) {
                // The format sheet has two groups; it stays open so both can be set in one visit.
                is Outcome.Ok -> local.update {
                    it.copy(
                        picker = if (kind ==
                            PickerKind.FORMAT
                        ) {
                            SettingsPickers.pickerFor(kind, result.value)
                        } else {
                            null
                        },
                    )
                }

                is Outcome.Err -> effects.send(SettingsEffect.Message(result.error.message))
            }
        }
    }

    // --- Text settings ---

    fun onEditText(kind: TextKind) {
        val s = state.value.settings
        local.update {
            it.copy(
                textEdit = when (kind) {
                    TextKind.SUBTITLE_LANGS -> TextEdit(
                        kind,
                        "Subtitle languages",
                        "e.g. en, de, pt-BR",
                        s.subtitleLangs,
                    )

                    TextKind.EXTRACTOR_ARGS -> TextEdit(
                        kind,
                        "Extractor arguments",
                        "e.g. youtube:player_client=web",
                        s.extractorArgs,
                    )
                },
            )
        }
    }

    fun onCloseText() = local.update { it.copy(textEdit = null) }

    fun onSaveText(kind: TextKind, value: String) {
        val text = value.trim()
        save { s ->
            when (kind) {
                TextKind.SUBTITLE_LANGS -> s.copy(subtitleLangs = normaliseLanguages(text))
                TextKind.EXTRACTOR_ARGS -> s.copy(extractorArgs = text)
            }
        }
        onCloseText()
    }

    // --- Save location ---

    fun onOpenSaveLocation() {
        viewModelScope.launch { local.update { it.copy(saveSheet = locations.info(null)) } }
    }

    fun onCloseSaveLocation() = local.update { it.copy(saveSheet = null) }

    fun onSaveDefault() = launch { locations.chooseDefault().also { closeSheetIfOk(it) } }

    fun onSaveAsk() = launch { locations.chooseAskEveryTime().also { closeSheetIfOk(it) } }

    fun onChooseFolder() {
        effects.trySend(SettingsEffect.PickFolder)
    }

    fun onFolderPicked(treeUri: String?) {
        if (treeUri == null) return
        launch { locations.chooseFolder(treeUri).unit().also { closeSheetIfOk(it) } }
    }

    // --- Engine, logs ---

    fun onCheckEngine() {
        if (local.value.engineBusy) return
        local.update { it.copy(engineBusy = true) }
        viewModelScope.launch {
            val result = engine.update()
            local.update { it.copy(engineBusy = false, engineVersion = engine.version()) }
            effects.send(
                SettingsEffect.Message(
                    when (result) {
                        is Outcome.Ok -> if (result.value.updated) {
                            "Engine updated to ${result.value.current}"
                        } else {
                            "Engine is up to date (${result.value.current})"
                        }

                        is Outcome.Err -> result.error.message
                    },
                ),
            )
        }
    }

    // --- App updates ---

    /** With a release already found, shows its prompt again; otherwise asks GitHub now. */
    fun onCheckUpdates() {
        val current = updates.state.value
        if (current.release != null) {
            updates.reopenPrompt()
        } else if (current != UpdateState.Checking) {
            awaitingCheck = true
            updates.checkNow()
        }
    }

    /** A found release opens the app's update sheet; only "nothing new" and failures need a message here. */
    private suspend fun onUpdateState(state: UpdateState) {
        if (!awaitingCheck || state == UpdateState.Idle || state == UpdateState.Checking) return
        awaitingCheck = false
        val message = when (state) {
            is UpdateState.UpToDate -> "Loadify is up to date (version ${state.currentVersion})"

            is UpdateState.Failed -> if (state.error is AppError.NoNetwork) {
                "No connection. Check again when you're online."
            } else {
                state.error.message
            }

            else -> null
        }
        message?.let { effects.send(SettingsEffect.Message(it)) }
    }

    fun onExportLogs(targetUri: String?) {
        if (targetUri == null) return
        viewModelScope.launch {
            effects.send(
                SettingsEffect.Message(
                    when (val result = logs.export(targetUri)) {
                        is Outcome.Ok -> "Logs saved"
                        is Outcome.Err -> result.error.message
                    },
                ),
            )
        }
    }

    // --- Helpers ---

    private fun closeSheetIfOk(result: Outcome<*, AppError>) {
        when (result) {
            is Outcome.Ok -> local.update { it.copy(saveSheet = null) }
            is Outcome.Err -> effects.trySend(SettingsEffect.Message(result.error.message))
        }
    }

    private fun save(transform: (Settings) -> Settings) = launch { repo.update(transform).unit() }

    private fun launch(block: suspend () -> Outcome<*, AppError>) {
        viewModelScope.launch {
            val result = block()
            if (result is Outcome.Err) effects.send(SettingsEffect.Message(result.error.message))
        }
    }

    private fun Outcome<*, AppError>.unit(): Outcome<Unit, AppError> = when (this) {
        is Outcome.Ok -> Outcome.Ok(Unit)
        is Outcome.Err -> this
    }

    private fun saveLabel(s: Settings): String {
        val folder = s.saveLocationUri
        return when {
            s.askEveryTime -> "Ask every time"

            s.saveLocationType == DestinationType.SAF_TREE && folder != null ->
                locations.label(Destination.SafTree(folder), null)

            else -> "Movies, Music/Loadify"
        }
    }

    private fun sheetUi(info: SaveLocationInfo) = SaveLocationUi(
        selected = when (info.mode) {
            SaveMode.DEFAULT -> SaveChoice.DEFAULT
            SaveMode.FOLDER -> SaveChoice.FOLDER
            SaveMode.ASK -> SaveChoice.ASK
        },
        defaultLabel = "Video in Movies/Loadify, audio in Music/Loadify",
        folderLabel = info.folderLabel,
        freeSpace = info.freeBytes?.let { "${Formatters.bytes(it)} free" },
        folderError = info.folderProblem?.let {
            "Loadify lost access to this folder. Choose it again or pick another."
        },
    )

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        /** "EN, de ,pt-br" → "en,de,pt-br": deduplicated, only plausible language tags kept. */
        internal fun normaliseLanguages(text: String): String =
            text.split(',', ' ', ';').map { it.trim().lowercase() }
                .filter { LANGUAGE.matches(it) }
                .distinct()
                .joinToString(",")

        private val LANGUAGE = Regex("[a-z]{2,3}(-[a-z0-9]{2,8})*")

        /** Row text for each pipeline state. O(1). */
        internal fun appUpdateRow(state: UpdateState, currentVersion: String): AppUpdateRow {
            val next = state.release?.version
            return when (state) {
                UpdateState.Idle -> AppUpdateRow("Check", "You have version $currentVersion")

                UpdateState.Checking -> AppUpdateRow("Checking…", "You have version $currentVersion")

                is UpdateState.UpToDate -> AppUpdateRow("Check", "Up to date · version $currentVersion")

                is UpdateState.Available -> AppUpdateRow("Update", "Version $next is available")

                is UpdateState.NeedsInstallPermission -> AppUpdateRow(
                    "Update",
                    "Version $next · allow installs to continue",
                )

                is UpdateState.Downloading -> AppUpdateRow("${state.percent}%", "Downloading version $next")

                is UpdateState.Verifying -> AppUpdateRow("Checking…", "Checking version $next")

                is UpdateState.ReadyToInstall -> AppUpdateRow("Install", "Version $next is downloaded")

                is UpdateState.Installing -> AppUpdateRow("Installing…", "Confirm in Android's installer")

                is UpdateState.Failed -> AppUpdateRow(
                    if (state.error.retryable) "Retry" else "Details",
                    state.error.title,
                )
            }
        }
    }
}
