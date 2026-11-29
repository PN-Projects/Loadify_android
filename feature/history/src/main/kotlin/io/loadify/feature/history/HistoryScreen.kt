package io.loadify.feature.history

import android.content.ClipData
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.input.TextFieldState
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import io.loadify.core.data.repository.HistoryFilter
import io.loadify.core.ui.components.ChipItem
import io.loadify.core.ui.components.EmptyState
import io.loadify.core.ui.components.GhostButton
import io.loadify.core.ui.components.ListThumbnail
import io.loadify.core.ui.components.LoadifyBottomSheet
import io.loadify.core.ui.components.LoadifyField
import io.loadify.core.ui.components.LoadifyToggleRow
import io.loadify.core.ui.components.MediaRow
import io.loadify.core.ui.components.PrimaryButton
import io.loadify.core.ui.components.ScreenHeader
import io.loadify.core.ui.components.SectionLabel
import io.loadify.core.ui.components.SegmentedChips
import io.loadify.core.ui.components.SettingRow
import io.loadify.core.ui.components.Thumbnail
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.icons.LoadifyIllustration
import io.loadify.core.ui.platform.MediaIntents
import io.loadify.core.ui.platform.ObserveEffects
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyTheme
import kotlinx.coroutines.launch

private val FILTERS = listOf(
    HistoryFilter.ALL to ChipItem("All"),
    HistoryFilter.VIDEO to ChipItem("Videos"),
    HistoryFilter.AUDIO to ChipItem("Music"),
    HistoryFilter.FAILED to ChipItem("Failed"),
)

@Composable
internal fun HistoryRoute(
    onAnalyze: (String) -> Unit,
    onMessage: (String) -> Unit,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val items = viewModel.entries.collectAsLazyPagingItems()
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    ObserveEffects(viewModel.effect) { effect ->
        when (effect) {
            is HistoryEffect.Open -> if (!MediaIntents.open(context, effect.uri, effect.mime)) {
                onMessage("No app here can open this file.")
            }

            is HistoryEffect.Share -> if (!MediaIntents.share(context, effect.uri, effect.mime)) {
                onMessage("Nothing to share it with.")
            }

            is HistoryEffect.CopyLink -> scope.launch {
                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Link", effect.url)))
                onMessage("Link copied")
            }

            is HistoryEffect.Analyze -> onAnalyze(effect.url)

            is HistoryEffect.Message -> onMessage(effect.text)

            HistoryEffect.Refresh -> items.refresh()
        }
    }
    val actions = HistoryActions(
        onFilter = viewModel::onFilter,
        onOpen = viewModel::onOpen,
        onShowActions = viewModel::onShowActions,
        onHideActions = viewModel::onHideActions,
        onShare = viewModel::onShare,
        onCopyLink = viewModel::onCopyLink,
        onDownloadAgain = viewModel::onDownloadAgain,
        onRetry = viewModel::onRetry,
        onDeleteFile = viewModel::onDeleteFile,
        onRemove = viewModel::onRemove,
        onClear = viewModel::onClear,
    )
    HistoryScreen(state, viewModel.query, items, actions)
    state.actionsFor?.let { item -> RowActionsSheet(item, actions) }
    if (state.confirmClear) ClearSheet(onConfirm = viewModel::onConfirmClear, onDismiss = viewModel::onDismissClear)
}

/** Every History callback; the screen never sees the ViewModel. */
internal data class HistoryActions(
    val onFilter: (HistoryFilter) -> Unit = {},
    val onOpen: (HistoryItem) -> Unit = {},
    val onShowActions: (HistoryItem) -> Unit = {},
    val onHideActions: () -> Unit = {},
    val onShare: (HistoryItem) -> Unit = {},
    val onCopyLink: (HistoryItem) -> Unit = {},
    val onDownloadAgain: (HistoryItem) -> Unit = {},
    val onRetry: (HistoryItem) -> Unit = {},
    val onDeleteFile: (HistoryItem) -> Unit = {},
    val onRemove: (HistoryItem) -> Unit = {},
    val onClear: () -> Unit = {},
)

/** History. */
@Composable
internal fun HistoryScreen(
    state: HistoryUiState,
    query: TextFieldState,
    items: LazyPagingItems<HistoryEntry>,
    actions: HistoryActions,
    modifier: Modifier = Modifier,
) {
    val loaded = items.loadState.refresh is LoadState.NotLoading
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = LoadifyDimens.ScreenPadding,
            end = LoadifyDimens.ScreenPadding,
            top = LoadifyDimens.TopPadding,
            bottom = 24.dp,
        ),
    ) {
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ScreenHeader("Saved") {
                    GhostButton(
                        "Clear list",
                        onClick = actions.onClear,
                        icon = LoadifyIcon.Trash,
                        enabled =
                            items.itemCount > 0,
                    )
                }
                LoadifyField(
                    state = query,
                    label = "Search saved files",
                    placeholder = "Search by name",
                    leadingIcon = LoadifyIcon.Search,
                    imeAction = ImeAction.Search,
                )
                SegmentedChips(
                    items = FILTERS.map { it.second },
                    selectedIndex = FILTERS.indexOfFirst { it.first == state.filter },
                    onSelect = { actions.onFilter(FILTERS[it].first) },
                )
            }
        }
        if (loaded && items.itemCount == 0) {
            item(key = "empty") {
                if (state.searching) {
                    EmptyState(
                        LoadifyIllustration.EmptySearch,
                        "No matches.",
                        body = "Try other words or another filter.",
                    )
                } else {
                    EmptyState(
                        LoadifyIllustration.EmptyHistory,
                        "Nothing saved yet.",
                        body = "Videos and songs you download show up here.",
                    )
                }
            }
        }
        items(
            count = items.itemCount,
            key = items.itemKey {
                it.key
            },
            contentType = { items.peek(it)?.javaClass },
        ) { index ->
            when (val entry = items[index]) {
                is HistoryEntry.Day -> SectionLabel(entry.label, Modifier.semantics { heading() })
                is HistoryEntry.Row -> Row(entry.item, actions)
                null -> Unit
            }
        }
    }
}

@Composable
private fun Row(item: HistoryItem, actions: HistoryActions) {
    MediaRow(
        title = item.title,
        meta = item.meta,
        metaColor = if (item.failed) LoadifyColors.Error else LoadifyColors.Muted,
        onClick = { actions.onOpen(item) },
        thumbnail = {
            if (item.failed) {
                Thumbnail(
                    null,
                    LoadifyIcon.Alert,
                    Modifier.size(LoadifyDimens.ThumbList),
                    iconTint = LoadifyColors.Error,
                )
            } else {
                ListThumbnail(item.thumbnailUrl, if (item.isAudio) LoadifyIcon.Music else LoadifyIcon.Video)
            }
        },
    ) {
        when {
            item.failed -> GhostButton("Try again", onClick = {
                actions.onRetry(item)
            }, icon = LoadifyIcon.Retry, accent = true)

            item.missing -> GhostButton("Remove", onClick = { actions.onRemove(item) }, icon = LoadifyIcon.X)

            else -> {
                GhostButton(
                    "Play",
                    onClick = { actions.onOpen(item) },
                    contentDescription = "Play ${item.title}",
                )
                GhostButton(
                    null,
                    onClick = { actions.onShowActions(item) },
                    icon = LoadifyIcon.More,
                    contentDescription = "More actions for ${item.title}",
                    iconSize = LoadifyDimens.Icon,
                )
            }
        }
    }
}

/** The row "···" menu as a sheet: large targets, works with TalkBack and large fonts. */
@Composable
private fun RowActionsSheet(item: HistoryItem, actions: HistoryActions) {
    LoadifyBottomSheet(onDismiss = actions.onHideActions) {
        Text(item.title, style = LoadifyTheme.type.title, color = LoadifyColors.OnSurface, maxLines = 2)
        Text(
            item.meta,
            style = LoadifyTheme.type.caption,
            color = LoadifyColors.Muted,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        if (!item.failed && !item.missing) {
            SettingRow(LoadifyIcon.ExternalLink, "Open", "", onClick = {
                actions.onHideActions()
                actions.onOpen(item)
            })
            SettingRow(LoadifyIcon.Share, "Send to someone", "", onClick = { actions.onShare(item) })
        }
        SettingRow(LoadifyIcon.Copy, "Copy the original link", "", onClick = { actions.onCopyLink(item) })
        SettingRow(LoadifyIcon.Download, "Download it again", "", onClick = { actions.onDownloadAgain(item) })
        if (!item.failed && !item.missing) {
            SettingRow(LoadifyIcon.Trash, "Delete the file from my phone", "", onClick = { actions.onDeleteFile(item) })
        }
        SettingRow(LoadifyIcon.X, "Hide from this list", "", onClick = { actions.onRemove(item) })
    }
}

@Composable
private fun ClearSheet(onConfirm: (Boolean) -> Unit, onDismiss: () -> Unit) {
    var deleteFiles by rememberSaveable { mutableStateOf(false) }
    LoadifyBottomSheet(onDismiss = onDismiss) {
        Text(
            "Clear the whole list?",
            style = LoadifyTheme.type.title,
            color = LoadifyColors.OnSurface,
            modifier = Modifier.semantics {
                heading()
            },
        )
        Text(
            "Removes every finished and failed item from this list.",
            style = LoadifyTheme.type.body,
            color = LoadifyColors.Muted,
            modifier = Modifier.padding(top = 8.dp),
        )
        LoadifyToggleRow(
            icon = LoadifyIcon.Trash,
            title = "Also delete the files",
            checked = deleteFiles,
            onCheckedChange = { deleteFiles = it },
            subtitle = if (deleteFiles) {
                "Saved videos and audio are deleted too"
            } else {
                "Your saved files stay where they are"
            },
        )
        PrimaryButton("Clear the list", onClick = { onConfirm(deleteFiles) }, modifier = Modifier.padding(top = 16.dp))
    }
}
