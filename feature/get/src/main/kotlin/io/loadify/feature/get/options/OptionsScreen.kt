package io.loadify.feature.get.options

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.loadify.core.ui.components.ErrorBanner
import io.loadify.core.ui.components.GhostButton
import io.loadify.core.ui.components.Hairline
import io.loadify.core.ui.components.HairlineProgress
import io.loadify.core.ui.components.LoadifyChip
import io.loadify.core.ui.components.LoadifyToggleRow
import io.loadify.core.ui.components.PrimaryButton
import io.loadify.core.ui.components.QualityRow
import io.loadify.core.ui.components.SaveLocationSheet
import io.loadify.core.ui.components.SectionLabel
import io.loadify.core.ui.components.Thumbnail
import io.loadify.core.ui.components.TopBar
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.icons.LoadifyIconView
import io.loadify.core.ui.platform.MediaIntents
import io.loadify.core.ui.platform.ObserveEffects
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyShapes
import io.loadify.core.ui.theme.LoadifyTheme
import kotlinx.collections.immutable.persistentListOf

private const val THUMB_ASPECT = 16f / 9f

@Composable
internal fun OptionsRoute(
    onBack: () -> Unit,
    onQueued: (Int) -> Unit,
    onMessage: (String) -> Unit,
    viewModel: OptionsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Survives the picker activity and process death, so the result goes to the right action.
    var folderPurpose by rememberSaveable { mutableStateOf(FolderPurpose.SETTING) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        viewModel.onFolderPicked(uri?.toString(), folderPurpose)
    }
    // Android 8–9 only: public folders need WRITE_EXTERNAL_STORAGE (maxSdk 28 in the manifest).
    val legacyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            viewModel.onDownload()
        } else {
            onMessage(
                "Loadify needs storage access to save files on this Android version.",
            )
        }
    }
    ObserveEffects(viewModel.effect) { effect ->
        when (effect) {
            is OptionsEffect.Queued -> onQueued(effect.count)

            is OptionsEffect.Message -> onMessage(effect.text)

            is OptionsEffect.PickFolder -> {
                folderPurpose = effect.purpose
                pickFolder.launch(null)
            }

            is OptionsEffect.OpenFile -> if (!MediaIntents.open(context, effect.uri, effect.mime)) {
                onMessage("No app here can open this file.")
            }

            is OptionsEffect.PlayPreview -> if (!MediaIntents.openStream(context, effect.url)) {
                onMessage("No app here can play this preview.")
            }
        }
    }
    OptionsScreen(
        state = state,
        actions = OptionsActions(
            onBack = onBack,
            onTab = viewModel::onTab,
            onSelect = viewModel::onSelect,
            onToggleMore = viewModel::onToggleMore,
            onToggleSubtitles = viewModel::onToggleSubtitles,
            onToggleSubtitle = viewModel::onToggleSubtitle,
            onEmbedSubtitles = viewModel::onEmbedSubtitles,
            onPlayPreview = viewModel::onPlayPreview,
            onChangeLocation = viewModel::onChangeLocation,
            onOpenSaved = viewModel::onOpenSaved,
            onDownload = {
                val needsLegacy = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                    PackageManager.PERMISSION_GRANTED
                if (needsLegacy) {
                    legacyPermission.launch(
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    )
                } else {
                    viewModel.onDownload()
                }
            },
        ),
    )
    state.sheet?.let { sheet ->
        SaveLocationSheet(
            state = sheet,
            onSelectDefault = viewModel::onSelectDefault,
            onChooseFolder = viewModel::onChooseFolder,
            onSelectAsk = viewModel::onSelectAsk,
            onDismiss = viewModel::onDismissSheet,
        )
    }
}

/** Every callback of the Options screen, grouped so the screen stays a two-argument function. */
internal data class OptionsActions(
    val onBack: () -> Unit = {},
    val onTab: (MediaTab) -> Unit = {},
    val onSelect: (String) -> Unit = {},
    val onToggleMore: () -> Unit = {},
    val onToggleSubtitles: () -> Unit = {},
    val onToggleSubtitle: (String) -> Unit = {},
    val onEmbedSubtitles: (Boolean) -> Unit = {},
    val onPlayPreview: () -> Unit = {},
    val onChangeLocation: () -> Unit = {},
    val onOpenSaved: () -> Unit = {},
    val onDownload: () -> Unit = {},
)

/** Options. Stateless. */
@Composable
internal fun OptionsScreen(state: OptionsUiState, actions: OptionsActions, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(
            horizontal = LoadifyDimens.ScreenPadding,
        ).padding(top = LoadifyDimens.TopPadding),
    ) {
        TopBar("Back", LoadifyIcon.ChevronLeft, actions.onBack, trailingText = state.header?.host)
        val header = state.header
        when {
            state.error != null -> ErrorBanner(
                title = state.error.title,
                message = state.error.message,
                modifier = Modifier.padding(top = 24.dp),
                actionLabel = "Back",
                onAction = actions.onBack,
            )

            state.loading || header == null -> Column(Modifier.padding(top = 24.dp)) {
                Text("Reading the page again…", style = LoadifyTheme.type.title, color = LoadifyColors.OnSurface)
                HairlineProgress(null, Modifier.padding(vertical = 20.dp))
            }

            else -> {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    Header(header, actions.onPlayPreview)
                    state.alreadySaved?.let { AlreadySavedNote(it, actions.onOpenSaved) }
                    Chips(state, actions)
                    if (state.subtitlesOn) SubtitlePanel(state, actions)
                    QualityList(state, actions)
                    SaveToRow(state.saveTo, actions.onChangeLocation)
                }
                PrimaryButton(
                    text = state.buttonLabel,
                    onClick = actions.onDownload,
                    enabled = !state.busy && state.selectedKey != null,
                    leadingIcon = LoadifyIcon.Download,
                    confirmHaptic = true,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Column(Modifier.padding(top = 8.dp, bottom = 24.dp)) {
                    state.dataHint?.let { Text(it, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted) }
                }
            }
        }
    }
}

@Composable
private fun Header(header: OptionsHeader, onPlay: () -> Unit) {
    val playable = header.previewUrl != null
    Thumbnail(
        url = header.thumbnailUrl,
        fallbackIcon = LoadifyIcon.Video,
        modifier = Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .aspectRatio(THUMB_ASPECT)
            .then(
                if (playable) {
                    Modifier.clickable(
                        role = Role.Button,
                        onClickLabel = "Play preview",
                        onClick = onPlay,
                    )
                } else {
                    Modifier
                },
            ),
        shape = LoadifyShapes.Thumbnail,
        duration = header.duration,
        // The glyph only appears when tapping can really play something.
        showPlay = playable,
    )
    Text(
        header.title,
        style = LoadifyTheme.type.title,
        color = LoadifyColors.OnSurface,
        modifier = Modifier.padding(top = 14.dp).semantics { heading() },
    )
    if (header.meta.isNotEmpty()) {
        Text(
            header.meta,
            style = LoadifyTheme.type.caption,
            color = LoadifyColors.Muted,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/** Informational, not blocking: downloading the same link again stays one tap away. */
@Composable
private fun AlreadySavedNote(saved: AlreadySaved, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LoadifyIconView(
            LoadifyIcon.Check,
            contentDescription = null,
            size = LoadifyDimens.IconSmall,
            tint = LoadifyColors.Muted,
        )
        Text(saved.text, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted, modifier = Modifier.weight(1f))
        GhostButton("Open", onClick = onOpen, accent = true, contentDescription = "Open the saved file")
    }
}

@Composable
private fun Chips(state: OptionsUiState, actions: OptionsActions) {
    FlowRow(
        Modifier.padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.tabs.forEach { tab ->
                LoadifyChip(
                    text = if (tab == MediaTab.VIDEO) "Video" else "Sound only",
                    selected = state.tab == tab,
                    onClick = { actions.onTab(tab) },
                    icon = if (tab == MediaTab.VIDEO) LoadifyIcon.Video else LoadifyIcon.Music,
                )
            }
        }
        if (state.subtitlesAvailable) {
            // An add-on, not a third tab: it toggles and expands the language list.
            LoadifyChip(
                text = "Subtitles",
                selected = state.subtitlesOn,
                onClick = actions.onToggleSubtitles,
                icon = LoadifyIcon.Captions,
                role = Role.Checkbox,
            )
        }
    }
}

@Composable
private fun SubtitlePanel(state: OptionsUiState, actions: OptionsActions) {
    FlowRow(
        Modifier.padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.subtitles.forEach { sub ->
            LoadifyChip(sub.label, sub.selected, onClick = { actions.onToggleSubtitle(sub.key) }, role = Role.Checkbox)
        }
    }
    if (state.canEmbedSubtitles) {
        LoadifyToggleRow(
            icon = LoadifyIcon.Captions,
            title = "Embed in video",
            checked = state.embedSubtitles,
            onCheckedChange = actions.onEmbedSubtitles,
            subtitle = if (state.embedSubtitles) "Inside the file" else "Separate subtitle file",
        )
    }
}

@Composable
private fun QualityList(state: OptionsUiState, actions: OptionsActions) {
    SectionLabel("Pick a quality", Modifier.padding(top = 0.dp))
    Column(Modifier.selectableGroup()) {
        state.rows.forEach { row -> Quality(row, state.selectedKey, actions.onSelect) }
        if (state.moreRows.isNotEmpty()) {
            GhostButton(
                if (state.showMore) "Fewer formats" else "More formats",
                onClick = actions.onToggleMore,
                icon = LoadifyIcon.Layers,
            )
            if (state.showMore) state.moreRows.forEach { row -> Quality(row, state.selectedKey, actions.onSelect) }
        }
    }
    if (state.sizeUnknown) {
        Text(
            "Size unknown until the download starts.",
            style = LoadifyTheme.type.caption,
            color = LoadifyColors.Muted,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

private val FRIENDLY_NAMES = mapOf("4K" to "Sharpest (4K)", "FHD" to "Full HD", "HD" to "HD", "SD" to "Small")

@Composable
private fun Quality(row: OptionRow, selectedKey: String?, onSelect: (String) -> Unit) {
    // Everyday names lead; the technical label moves to the detail line.
    val name = FRIENDLY_NAMES[row.badge]
    QualityRow(
        label = name ?: row.label,
        container = if (name != null) "${row.label} · ${row.container}" else row.container,
        size = row.size,
        selected = row.key == selectedKey,
        onClick = { onSelect(row.key) },
        badge = row.badge.takeIf { name == null },
        detail = row.detail,
    )
}

@Composable
private fun SaveToRow(label: String, onChange: () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LoadifyIconView(LoadifyIcon.Folder, contentDescription = null, tint = LoadifyColors.Muted)
            Column(Modifier.weight(1f)) {
                Text("Saves to", style = LoadifyTheme.type.caption, color = LoadifyColors.Muted)
                Text(label, style = LoadifyTheme.type.bodyStrong, color = LoadifyColors.OnSurface)
            }
            GhostButton("Change", onClick = onChange, contentDescription = "Change save location")
        }
    }
}

@Preview(widthDp = 390, heightDp = 844, showBackground = true, backgroundColor = 0xFF0D0D0C)
@Composable
private fun OptionsPreview() {
    LoadifyTheme {
        OptionsScreen(
            OptionsUiState(
                loading = false,
                header = OptionsHeader(
                    "youtu.be/Ab3kQ9",
                    "How a lens bends light",
                    "Optics Atelier · 12:48",
                    null,
                    "12:48",
                    null,
                ),
                tabs = persistentListOf(MediaTab.VIDEO, MediaTab.AUDIO),
                rows = persistentListOf(
                    OptionRow("a", "2160p", "MP4", "412 MB", "4K", null),
                    OptionRow("b", "1080p", "MP4", "148 MB", "FHD", null),
                    OptionRow("c", "720p", "MP4", "76 MB", "HD", null),
                    OptionRow("d", "480p", "MP4", "38 MB", "SD", null),
                ),
                selectedKey = "b",
                subtitlesAvailable = true,
                saveTo = "Movies/Loadify",
                buttonLabel = "Download · 1080p · 148 MB",
            ),
            OptionsActions(),
        )
    }
}
