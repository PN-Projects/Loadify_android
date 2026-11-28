package io.loadify.feature.get.playlist

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.loadify.core.ui.components.CheckRow
import io.loadify.core.ui.components.ErrorBanner
import io.loadify.core.ui.components.GhostButton
import io.loadify.core.ui.components.HairlineProgress
import io.loadify.core.ui.components.ListThumbnail
import io.loadify.core.ui.components.LoadifyBottomSheet
import io.loadify.core.ui.components.LoadifyField
import io.loadify.core.ui.components.PrimaryButton
import io.loadify.core.ui.components.TopBar
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.platform.ObserveEffects
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyTheme
import java.util.BitSet
import kotlinx.collections.immutable.persistentListOf

@Composable
internal fun PlaylistRoute(
    onBack: () -> Unit,
    onContinue: (probeKey: String, items: String) -> Unit,
    onMessage: (String) -> Unit,
    viewModel: PlaylistViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ObserveEffects(viewModel.effect) { effect ->
        when (effect) {
            is PlaylistEffect.Continue -> onContinue(effect.probeKey, effect.items)
            is PlaylistEffect.Message -> onMessage(effect.text)
        }
    }
    PlaylistScreen(
        state = state,
        range = viewModel.range,
        actions = PlaylistActions(
            onBack = onBack,
            onToggle = viewModel::onToggle,
            onSelectAll = viewModel::onSelectAll,
            onSelectNone = viewModel::onSelectNone,
            onFit = viewModel::onFitToSpace,
            onContinue = viewModel::onContinue,
        ),
    )
    state.fit?.let { proposal ->
        LoadifyBottomSheet(onDismiss = viewModel::onDismissFit) {
            Text(
                "Fit to free space",
                style = LoadifyTheme.type.title,
                color = LoadifyColors.OnSurface,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                proposal.summary,
                style = LoadifyTheme.type.body,
                color = LoadifyColors.OnSurface,
                modifier = Modifier.padding(top = 12.dp),
            )
            proposal.note?.let { Text(it, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted) }
            PrimaryButton(
                "Select these ${proposal.indices.size}",
                onClick = viewModel::onApplyFit,
                enabled = proposal.indices.isNotEmpty(),
                modifier = Modifier.padding(top = 20.dp),
            )
        }
    }
}

internal data class PlaylistActions(
    val onBack: () -> Unit = {},
    val onToggle: (Int, Boolean) -> Unit = { _, _ -> },
    val onSelectAll: () -> Unit = {},
    val onSelectNone: () -> Unit = {},
    val onFit: () -> Unit = {},
    val onContinue: () -> Unit = {},
)

/** Playlist picker. Virtualised list with stable keys; sticky Continue button. */
@Composable
internal fun PlaylistScreen(
    state: PlaylistUiState,
    range: TextFieldState,
    actions: PlaylistActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxSize().padding(
            horizontal = LoadifyDimens.ScreenPadding,
        ).padding(top = LoadifyDimens.TopPadding),
    ) {
        TopBar("Back", LoadifyIcon.ChevronLeft, actions.onBack, trailingText = state.host)
        when {
            state.error != null -> ErrorBanner(state.error.title, state.error.message, Modifier.padding(top = 24.dp))

            state.loading -> HairlineProgress(null, Modifier.padding(vertical = 24.dp))

            else -> {
                LazyColumn(Modifier.weight(1f)) {
                    item(key = "header") { Header(state, range, actions) }
                    items(state.rows, key = { it.index }) { row ->
                        CheckRow(
                            title = row.title,
                            meta = row.meta,
                            checked = row.index in state.selection,
                            onCheckedChange = { actions.onToggle(row.index, it) },
                            thumbnail = { ListThumbnail(row.thumbnailUrl, LoadifyIcon.Video) },
                        )
                    }
                }
                PrimaryButton(
                    text = "Continue · ${state.selection.count} selected",
                    onClick = actions.onContinue,
                    enabled = state.selection.count > 0,
                    trailingIcon = LoadifyIcon.ArrowRight,
                    modifier = Modifier.padding(top = 12.dp, bottom = 24.dp),
                )
            }
        }
    }
}

@Composable
private fun Header(state: PlaylistUiState, range: TextFieldState, actions: PlaylistActions) {
    Column {
        Text(
            state.title,
            style = LoadifyTheme.type.title,
            color = LoadifyColors.OnSurface,
            modifier = Modifier.padding(top = 8.dp).semantics { heading() },
        )
        Text(
            state.subtitle,
            style = LoadifyTheme.type.caption,
            color = LoadifyColors.Muted,
            modifier = Modifier.padding(top = 2.dp, bottom = 16.dp),
        )
        LoadifyField(
            state = range,
            label = "Items to download",
            placeholder = "e.g. 1-5, 8, 10-12",
            leadingIcon = LoadifyIcon.List,
            error = state.rangeError,
            keyboardType = KeyboardType.Text,
        )
        Row(Modifier.padding(top = 8.dp)) {
            GhostButton("Select all", onClick = actions.onSelectAll)
            GhostButton("None", onClick = actions.onSelectNone)
            GhostButton("Fit to free space", onClick = actions.onFit, icon = LoadifyIcon.HardDrive, accent = true)
        }
    }
}

@Preview(widthDp = 390, heightDp = 844, showBackground = true, backgroundColor = 0xFF0B0A0E)
@Composable
private fun PlaylistPreview() {
    LoadifyTheme {
        PlaylistScreen(
            PlaylistUiState(
                loading = false,
                host = "youtube.com/playlist",
                title = "Optics, a short course",
                subtitle = "24 items · ~3.1 GB",
                rows = persistentListOf(
                    PlaylistRow(1, "How a lens bends light", "12:48 · ~148 MB", null),
                    PlaylistRow(2, "Mirrors and focus", "9:02 · ~96 MB", null),
                ),
                selection = Selection(BitSet().apply { set(0) }),
            ),
            rememberTextFieldState("1"),
            PlaylistActions(),
        )
    }
}
