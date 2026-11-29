package io.loadify.feature.queue

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.loadify.core.ui.components.DownloadCard
import io.loadify.core.ui.components.EmptyState
import io.loadify.core.ui.components.GhostButton
import io.loadify.core.ui.components.ListThumbnail
import io.loadify.core.ui.components.ScreenHeader
import io.loadify.core.ui.components.SectionLabel
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.icons.LoadifyIllustration
import io.loadify.core.ui.platform.ObserveEffects
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyTheme
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch

@Composable
internal fun ActiveRoute(
    onGoToGet: () -> Unit,
    onOpenSettings: () -> Unit,
    onMessage: (String) -> Unit,
    viewModel: ActiveViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var folderFor by rememberSaveable { mutableStateOf<Long?>(null) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        folderFor?.let { viewModel.onFolderPicked(it, uri?.toString()) }
        folderFor = null
    }
    ObserveEffects(viewModel.effect) { effect ->
        when (effect) {
            is ActiveEffect.Message -> onMessage(effect.text)

            is ActiveEffect.PickFolder -> {
                folderFor = effect.jobId
                pickFolder.launch(null)
            }

            ActiveEffect.OpenSettings -> onOpenSettings()

            ActiveEffect.OpenStorageSettings -> try {
                context.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                onMessage("Open your phone's storage settings to free up space.")
            }
        }
    }
    ActiveScreen(
        state = state,
        actions = ActiveActions(
            onGoToGet = onGoToGet,
            onPause = viewModel::onPause,
            onResume = viewModel::onResume,
            onCancel = viewModel::onCancel,
            onRetry = viewModel::onRetry,
            onDismiss = viewModel::onDismiss,
            onDetails = viewModel::onDetails,
            onChooseFolder = viewModel::onChooseFolder,
            onRemoveWaiting = viewModel::onRemoveWaiting,
            onMove = viewModel::onMove,
        ),
    )
    state.cancelPrompt?.let { CancelSheet(it, viewModel::onConfirmCancel, viewModel::onDismissPrompt) }
    state.failure?.let { failure ->
        FailureSheet(
            failure = failure,
            onAction = viewModel::onFailureAction,
            onDismissJob = { viewModel.onDismiss(failure.id) },
            onCopy = {
                scope.launch {
                    val text = listOfNotNull(failure.details, failure.logTail).joinToString("\n\n")
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Loadify error", text)))
                    onMessage("Details copied")
                }
            },
            onClose = viewModel::onCloseDetails,
        )
    }
}

internal data class ActiveActions(
    val onGoToGet: () -> Unit = {},
    val onPause: (Long) -> Unit = {},
    val onResume: (Long) -> Unit = {},
    val onCancel: (Long) -> Unit = {},
    val onRetry: (Long) -> Unit = {},
    val onDismiss: (Long) -> Unit = {},
    val onDetails: (Long) -> Unit = {},
    val onChooseFolder: (Long) -> Unit = {},
    val onRemoveWaiting: (WaitingRow) -> Unit = {},
    val onMove: (Int, Int) -> Unit = { _, _ -> },
)

/** Active. Stateless. */
@Composable
internal fun ActiveScreen(state: ActiveUiState, actions: ActiveActions, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = LoadifyDimens.ScreenPadding,
            end = LoadifyDimens.ScreenPadding,
            top = LoadifyDimens.TopPadding,
            bottom = 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            ScreenHeader("Downloads") {
                val caption = when {
                    state.runningCount > 0 -> "${state.runningCount} downloading"
                    state.waiting.isNotEmpty() -> "${state.waiting.sumOf { it.ids.size }} waiting"
                    else -> null
                }
                caption?.let { Text(it, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted) }
            }
        }
        if (state.isEmpty) {
            item(key = "empty") {
                EmptyState(
                    LoadifyIllustration.EmptyActive,
                    "Nothing downloading.",
                    body = "Paste a link to begin.",
                    action = {
                        GhostButton(
                            "Start a new download",
                            onClick = actions.onGoToGet,
                            icon = LoadifyIcon.Link,
                            accent = true,
                        )
                    },
                )
            }
        }
        items(state.cards, key = { "c${it.id}" }) { card -> Card(card, actions) }
        if (state.waiting.isNotEmpty()) {
            item(key = "waiting-label") { SectionLabel("Waiting their turn", Modifier.padding(bottom = 0.dp)) }
            itemsIndexed(state.waiting, key = { _, row -> "w${row.key}" }) { index, row ->
                WaitingItem(
                    row = row,
                    index = index,
                    count = state.waiting.size,
                    onRemove = { actions.onRemoveWaiting(row) },
                    onMove = actions.onMove,
                )
            }
        }
        if (!state.isEmpty && !state.loading) {
            item(key = "footer") {
                Text(
                    "Downloads keep going when the screen is off. " +
                        "Failed ones stay here until you retry or dismiss them.",
                    style = LoadifyTheme.type.caption,
                    color = LoadifyColors.Muted,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun Card(card: JobCard, actions: ActiveActions) {
    DownloadCard(
        title = card.title,
        meta = card.meta,
        progress = card.progress,
        postProcessing = card.kind == CardKind.PROCESSING,
        statusLine = card.statusLine,
        speedLine = card.speedLine,
        etaLine = card.etaLine,
        statusIsError = card.kind == CardKind.FAILED || card.kind == CardKind.FOLDER_LOST,
    ) {
        when (card.kind) {
            CardKind.STARTING, CardKind.RUNNING, CardKind.PROCESSING -> {
                if (card.kind != CardKind.PROCESSING) {
                    GhostButton("Pause", onClick = { actions.onPause(card.id) }, icon = LoadifyIcon.Pause)
                }
                GhostButton("Cancel", onClick = { actions.onCancel(card.id) }, icon = LoadifyIcon.X)
            }

            CardKind.PAUSED, CardKind.WAITING_NETWORK -> {
                GhostButton("Resume", onClick = { actions.onResume(card.id) }, icon = LoadifyIcon.Play, accent = true)
                GhostButton("Cancel", onClick = { actions.onCancel(card.id) }, icon = LoadifyIcon.X)
            }

            CardKind.FOLDER_LOST -> {
                GhostButton("Choose folder", onClick = {
                    actions.onChooseFolder(card.id)
                }, icon = LoadifyIcon.Folder, accent = true)
                GhostButton("Cancel", onClick = { actions.onCancel(card.id) }, icon = LoadifyIcon.X)
            }

            CardKind.FAILED -> {
                GhostButton("Retry", onClick = { actions.onRetry(card.id) }, icon = LoadifyIcon.Retry, accent = true)
                GhostButton("Details", onClick = { actions.onDetails(card.id) }, icon = LoadifyIcon.Info)
                GhostButton(
                    null,
                    onClick = { actions.onDismiss(card.id) },
                    icon = LoadifyIcon.X,
                    contentDescription = "Dismiss ${card.title}",
                )
            }
        }
    }
}

@Preview(widthDp = 390, heightDp = 844, showBackground = true, backgroundColor = 0xFF0D0D0C)
@Composable
private fun ActivePreview() {
    LoadifyTheme {
        ActiveScreen(
            ActiveUiState(
                loading = false,
                runningCount = 2,
                cards = persistentListOf(
                    previewCard(1, CardKind.RUNNING, "How a lens bends light", 0.62f).copy(
                        speedLine = "8.4 MB/s",
                        etaLine = "About 11 seconds left",
                    ),
                    previewCard(2, CardKind.PROCESSING, "Slow morning, field recordings", 0.92f).copy(
                        statusLine = "Merging audio and video",
                    ),
                ),
                waiting = persistentListOf(
                    WaitingRow("j3", persistentListOf(3L), "Evening raga, full set", "M4A · 61 MB", null, true, 0),
                ),
            ),
            ActiveActions(),
        )
    }
}

private fun previewCard(id: Long, kind: CardKind, title: String, progress: Float) = JobCard(
    id = id,
    kind = kind,
    title = title,
    meta = "1080p MP4 · 148 MB",
    thumbnailUrl = null,
    isAudio = false,
    progress = progress,
    percent = (progress * 100).toInt(),
    statusLine = null,
    speedLine = null,
    etaLine = null,
)
