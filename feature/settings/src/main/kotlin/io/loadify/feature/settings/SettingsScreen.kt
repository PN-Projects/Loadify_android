package io.loadify.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import io.loadify.core.ui.components.GhostButton
import io.loadify.core.ui.components.LoadifyBottomSheet
import io.loadify.core.ui.components.LoadifyField
import io.loadify.core.ui.components.LoadifyToggleRow
import io.loadify.core.ui.components.PrimaryButton
import io.loadify.core.ui.components.RadioRow
import io.loadify.core.ui.components.RowGroup
import io.loadify.core.ui.components.SaveLocationSheet
import io.loadify.core.ui.components.ScreenHeader
import io.loadify.core.ui.components.SectionLabel
import io.loadify.core.ui.components.SettingRow
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.platform.ObserveEffects
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsRoute(
    onOpenAbout: () -> Unit,
    onMessage: (String) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        viewModel.onFolderPicked(it?.toString())
    }
    val exportLogs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
        viewModel.onExportLogs(it?.toString())
    }
    ObserveEffects(viewModel.effect) { effect ->
        when (effect) {
            is SettingsEffect.Message -> onMessage(effect.text)
            SettingsEffect.PickFolder -> pickFolder.launch(null)
        }
    }
    SettingsScreen(
        state = state,
        actions = SettingsActions(
            onSaveLocation = viewModel::onOpenSaveLocation,
            onPicker = viewModel::onOpenPicker,
            onToggle = viewModel::onToggle,
            onCheckEngine = viewModel::onCheckEngine,
            onEditText = viewModel::onEditText,
            onExportLogs = { exportLogs.launch("loadify-log.txt") },
            onClearCache = {
                scope.launch {
                    // Thumbnails are the only cache; clearing it is always safe.
                    val loader = SingletonImageLoader.get(context)
                    loader.memoryCache?.clear()
                    withContext(Dispatchers.IO) { loader.diskCache?.clear() }
                    onMessage("Thumbnail cache cleared")
                }
            },
            onAbout = onOpenAbout,
            onCheckUpdates = viewModel::onCheckUpdates,
        ),
    )
    state.picker?.let { picker ->
        PickerSheet(picker, onPick = viewModel::onPick, onDismiss = viewModel::onClosePicker)
    }
    state.textEdit?.let { edit ->
        TextSheet(edit, onSave = viewModel::onSaveText, onDismiss = viewModel::onCloseText)
    }
    state.saveSheet?.let { sheet ->
        SaveLocationSheet(
            state = sheet,
            onSelectDefault = viewModel::onSaveDefault,
            onChooseFolder = viewModel::onChooseFolder,
            onSelectAsk = viewModel::onSaveAsk,
            onDismiss = viewModel::onCloseSaveLocation,
        )
    }
}

internal data class SettingsActions(
    val onSaveLocation: () -> Unit = {},
    val onPicker: (PickerKind) -> Unit = {},
    val onToggle: (Toggle, Boolean) -> Unit = { _, _ -> },
    val onCheckEngine: () -> Unit = {},
    val onEditText: (TextKind) -> Unit = {},
    val onExportLogs: () -> Unit = {},
    val onClearCache: () -> Unit = {},
    val onAbout: () -> Unit = {},
    val onCheckUpdates: () -> Unit = {},
)

/**
 * Settings: the handful most people need sit in three cards; everything else opens under
 * "More settings" so the first screen stays short. "Check for updates" is always the last row.
 */
@Composable
internal fun SettingsScreen(state: SettingsUiState, actions: SettingsActions, modifier: Modifier = Modifier) {
    val s = state.settings
    var more by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = LoadifyDimens.ScreenPadding)
            .padding(top = LoadifyDimens.TopPadding, bottom = 24.dp),
    ) {
        ScreenHeader("Settings")

        SectionLabel("Where files go")
        RowGroup {
            SettingRow(LoadifyIcon.Folder, "Save location", state.saveTo, actions.onSaveLocation)
            LoadifyToggleRow(
                LoadifyIcon.Help,
                "Ask every time",
                s.askEveryTime,
                { actions.onToggle(Toggle.ASK_EVERY_TIME, it) },
                subtitle = "Pick a folder for each download",
            )
        }

        SectionLabel("Downloading")
        RowGroup {
            SettingRow(LoadifyIcon.Film, "Quality", s.defaultQuality.label, { actions.onPicker(PickerKind.QUALITY) })
            LoadifyToggleRow(
                LoadifyIcon.Wifi,
                "Wi-Fi only",
                s.wifiOnly,
                { actions.onToggle(Toggle.WIFI_ONLY, it) },
                subtitle = "Don't use mobile data",
            )
            SettingRow(LoadifyIcon.List, "At the same time", "${s.maxParallel}", {
                actions.onPicker(PickerKind.PARALLEL)
            }, subtitle = "How many downloads run together")
        }

        SectionLabel("The app")
        RowGroup {
            SettingRow(
                LoadifyIcon.Monitor,
                "Site support",
                if (state.engineBusy) "Checking…" else "Check",
                actions.onCheckEngine,
                subtitle = state.engineVersion?.let { "yt-dlp $it" },
            )
            SettingRow(LoadifyIcon.Info, "About", "", actions.onAbout, subtitle = "Version, privacy, licences")
        }

        GhostButton(
            if (more) "Hide more settings" else "More settings",
            onClick = { more = !more },
            icon = LoadifyIcon.Sliders,
            modifier = Modifier.padding(top = 20.dp).align(Alignment.CenterHorizontally),
        )
        AnimatedVisibility(more) { MoreSettings(state, actions) }

        RowGroup(Modifier.padding(top = 20.dp)) {
            SettingRow(
                LoadifyIcon.Download,
                "Check for updates",
                state.appUpdate.value,
                actions.onCheckUpdates,
                subtitle = state.appUpdate.subtitle,
            )
        }
    }
}

@Composable
private fun MoreSettings(state: SettingsUiState, actions: SettingsActions) {
    val s = state.settings
    Column {
        SectionLabel("Files")
        RowGroup {
            SettingRow(LoadifyIcon.FileText, "File name", s.filenameTemplate.label, {
                actions.onPicker(PickerKind.FILE_NAME)
            })
            SettingRow(
                LoadifyIcon.Layers,
                "Format",
                "${s.defaultVideoContainer.label} / ${s.defaultAudioFormat.label}",
                { actions.onPicker(PickerKind.FORMAT) },
            )
            LoadifyToggleRow(
                LoadifyIcon.Image,
                "Embed thumbnail and tags",
                s.embedMetadata,
                { actions.onToggle(Toggle.EMBED_METADATA, it) },
                subtitle = "Cover art inside the file",
            )
            SettingRow(
                LoadifyIcon.Captions,
                "Subtitle languages",
                s.subtitleLangs.ifBlank { "Phone language" },
                { actions.onEditText(TextKind.SUBTITLE_LANGS) },
            )
        }

        SectionLabel("Speed")
        RowGroup {
            SettingRow(LoadifyIcon.Sliders, "Speed limit", SettingsPickers.speedLabel(s.speedLimitKbps), {
                actions.onPicker(PickerKind.SPEED)
            })
            LoadifyToggleRow(
                LoadifyIcon.Zap,
                "Turbo",
                s.turboAria2c,
                { actions.onToggle(Toggle.TURBO, it) },
                subtitle = "Several connections per file (aria2c)",
            )
            LoadifyToggleRow(
                LoadifyIcon.Retry,
                "Auto-resume",
                s.autoResume,
                { actions.onToggle(Toggle.AUTO_RESUME, it) },
                subtitle = "Continue after a restart or reconnect",
            )
        }

        SectionLabel("Site support updates")
        RowGroup {
            SettingRow(LoadifyIcon.Globe, "Update channel", s.engineChannel.label, {
                actions.onPicker(PickerKind.CHANNEL)
            })
            LoadifyToggleRow(
                LoadifyIcon.Download,
                "Check automatically",
                s.engineAutoCheck,
                { actions.onToggle(Toggle.ENGINE_AUTO_CHECK, it) },
                subtitle = "Once a day, on Wi-Fi, when nothing is downloading",
            )
            SettingRow(
                LoadifyIcon.Sliders,
                "Extractor arguments",
                s.extractorArgs.ifBlank { "None" },
                { actions.onEditText(TextKind.EXTRACTOR_ARGS) },
                subtitle = "For every link. Leave empty if unsure",
            )
        }

        SectionLabel("App updates")
        RowGroup {
            LoadifyToggleRow(
                LoadifyIcon.Download,
                "Check automatically",
                s.appUpdateAutoCheck,
                { actions.onToggle(Toggle.APP_UPDATE_AUTO_CHECK, it) },
                subtitle = "Once a day. Always asks before downloading",
            )
        }

        SectionLabel("Housekeeping")
        RowGroup {
            SettingRow(
                LoadifyIcon.FileText,
                "Export logs",
                "",
                actions.onExportLogs,
                subtitle = "Saved only where you choose",
            )
            SettingRow(LoadifyIcon.Trash, "Clear cache", "", actions.onClearCache, subtitle = "Thumbnails only")
        }
    }
}

@Composable
private fun PickerSheet(picker: Picker, onPick: (PickerKind, Int, String) -> Unit, onDismiss: () -> Unit) {
    LoadifyBottomSheet(onDismiss = onDismiss) {
        Text(
            picker.title,
            style = LoadifyTheme.type.title,
            color = LoadifyColors.OnSurface,
            modifier = Modifier.semantics {
                heading()
            },
        )
        picker.sections.forEachIndexed { index, section ->
            section.title?.let { SectionLabel(it) }
            section.options.forEach { option ->
                RadioRow(
                    title = option.label,
                    selected = option.key == section.selected,
                    onClick = { onPick(picker.kind, index, option.key) },
                )
            }
        }
    }
}

@Composable
private fun TextSheet(edit: TextEdit, onSave: (TextKind, String) -> Unit, onDismiss: () -> Unit) {
    val field = rememberTextFieldState(edit.value)
    LoadifyBottomSheet(onDismiss = onDismiss) {
        Text(
            edit.title,
            style = LoadifyTheme.type.title,
            color = LoadifyColors.OnSurface,
            modifier = Modifier.semantics {
                heading()
            },
        )
        LoadifyField(
            state = field,
            label = edit.title,
            placeholder = edit.hint,
            modifier = Modifier.padding(top = 16.dp),
            onImeAction = { onSave(edit.kind, field.text.toString()) },
        )
        PrimaryButton("Save", onClick = {
            onSave(edit.kind, field.text.toString())
        }, modifier = Modifier.padding(top = 16.dp))
    }
}

@Preview(widthDp = 390, heightDp = 1400, showBackground = true, backgroundColor = 0xFF0D0D0C)
@Composable
private fun SettingsPreview() {
    LoadifyTheme {
        SettingsScreen(
            SettingsUiState(saveTo = "Movies, Music/Loadify", engineVersion = "2026.11.23"),
            SettingsActions(),
        )
    }
}
