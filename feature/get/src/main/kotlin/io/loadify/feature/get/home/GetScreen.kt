package io.loadify.feature.get.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.loadify.core.ui.components.GhostButton
import io.loadify.core.ui.components.HelpButton
import io.loadify.core.ui.components.ListThumbnail
import io.loadify.core.ui.components.LoadifyCard
import io.loadify.core.ui.components.LoadifyField
import io.loadify.core.ui.components.LoadifyWordmark
import io.loadify.core.ui.components.MediaRow
import io.loadify.core.ui.components.PasteButton
import io.loadify.core.ui.components.PrimaryButton
import io.loadify.core.ui.components.SectionLabel
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.icons.LoadifyIconView
import io.loadify.core.ui.platform.MediaIntents
import io.loadify.core.ui.platform.ObserveEffects
import io.loadify.core.ui.platform.OnForegroundFocus
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyShapes
import io.loadify.core.ui.theme.LoadifyTheme
import kotlinx.collections.immutable.persistentListOf

/** Below this window height the three-line display headline would hide the link field. */
private val COMPACT_HEIGHT = 480.dp

@Composable
internal fun GetRoute(
    onAnalyze: (String) -> Unit,
    onBatch: (List<String>) -> Unit,
    onMessage: (String) -> Unit,
    viewModel: GetViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    OnForegroundFocus(viewModel::onForeground)
    ObserveEffects(viewModel.effect) { effect ->
        when (effect) {
            is GetEffect.Analyze -> onAnalyze(effect.url)

            is GetEffect.Batch -> onBatch(effect.urls)

            is GetEffect.OpenFile -> if (!MediaIntents.open(context, effect.uri, effect.mime)) {
                onMessage("No app here can open this file.")
            }
        }
    }
    GetScreen(
        state = state,
        input = viewModel.input,
        onPaste = viewModel::onPaste,
        onUseClipboard = viewModel::onUseClipboard,
        onAnalyze = viewModel::onAnalyze,
        onOpenRecent = viewModel::onOpenRecent,
    )
}

/** Home ("New") screen. Stateless. */
@Composable
internal fun GetScreen(
    state: GetUiState,
    input: TextFieldState,
    onPaste: () -> Unit,
    onUseClipboard: () -> Unit,
    onAnalyze: () -> Unit,
    onOpenRecent: (RecentItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = LoadifyDimens.ScreenPadding)
            .padding(top = LoadifyDimens.TopPadding, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = LoadifyDimens.HeaderHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            LoadifyWordmark()
            HelpButton()
        }
        // Short windows (landscape phones): a one-line headline keeps the link field on screen.
        val compactHeight = with(LocalDensity.current) {
            LocalWindowInfo.current.containerSize.height.toDp() < COMPACT_HEIGHT
        }
        Text(
            if (compactHeight) "Save a video or a song" else "Save a video\nor a song",
            style = if (compactHeight) LoadifyTheme.type.headline else LoadifyTheme.type.display,
            color = LoadifyColors.OnSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
        val copied = state.clipboardLink
        if (copied != null) ClipboardCard(copied, onUseClipboard)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (copied != null) "Or use a different link" else "Link to the video or song",
                style = LoadifyTheme.type.label,
                color = LoadifyColors.OnSurface,
            )
            val goLabel = if (state.linkCount > 1) "Go · ${state.linkCount} links" else "Go"
            LoadifyField(
                state = input,
                label = "Media link",
                placeholder = "https://",
                error = if (state.showInvalid) "That doesn't look like a web link." else null,
                imeAction = ImeAction.Go,
                keyboardType = KeyboardType.Uri,
                onImeAction = onAnalyze,
                // With a copied link on offer the card holds the one accent button, so Go stays small.
                trailing = if (copied != null) {
                    {
                        GhostButton(
                            goLabel,
                            onClick = onAnalyze,
                            icon = LoadifyIcon.ArrowRight,
                            accent = true,
                            enabled = state.linkCount > 0,
                        )
                    }
                } else {
                    null
                },
            )
            GhostButton(
                "Paste a copied link",
                onClick = onPaste,
                icon = LoadifyIcon.Clipboard,
                contentDescription = "Paste link from clipboard",
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            if (copied == null) {
                PrimaryButton(
                    text = goLabel,
                    onClick = onAnalyze,
                    enabled = state.linkCount > 0,
                    trailingIcon = LoadifyIcon.ArrowRight,
                )
            }
        }
        if (state.recent.isNotEmpty()) {
            Column {
                SectionLabel("Last saved", Modifier.padding(top = 0.dp))
                state.recent.forEach { item ->
                    MediaRow(
                        title = item.title,
                        meta = item.meta,
                        onClick = { onOpenRecent(item) },
                        thumbnail = {
                            ListThumbnail(
                                item.thumbnailUrl,
                                if (item.isAudio) LoadifyIcon.Music else LoadifyIcon.Video,
                            )
                        },
                    ) { GhostButton("Play", onClick = { onOpenRecent(item) }, icon = LoadifyIcon.Play) }
                }
            }
        }
    }
}

/** The link found on the clipboard, with the screen's one accent button. */
@Composable
private fun ClipboardCard(label: String, onUse: () -> Unit) {
    LoadifyCard {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            LoadifyIconView(LoadifyIcon.Clipboard, contentDescription = null, tint = LoadifyColors.OnSurface)
            Text("You copied a link", style = LoadifyTheme.type.bodyStrong, color = LoadifyColors.OnSurface)
        }
        Text(
            label,
            style = LoadifyTheme.type.button,
            color = LoadifyColors.OnSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
        )
        PrimaryButton("Use this link", onClick = onUse, trailingIcon = LoadifyIcon.ArrowRight)
    }
}

@Preview(widthDp = 390, heightDp = 844, showBackground = true, backgroundColor = 0xFF0D0D0C)
@Composable
private fun GetScreenPreview() {
    LoadifyTheme {
        GetScreen(
            state = GetUiState(
                clipboardLink = "youtu.be/Ab3kQ9",
                recent = persistentListOf(
                    RecentItem(
                        1,
                        "How a lens bends light",
                        "1080p MP4 · 148 MB",
                        null,
                        false,
                        "content://x",
                        "video/mp4",
                    ),
                ),
            ),
            input = rememberTextFieldState(),
            onPaste = {},
            onUseClipboard = {},
            onAnalyze = {},
            onOpenRecent = {},
        )
    }
}
