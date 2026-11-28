package io.loadify.feature.get.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.loadify.core.ui.components.GhostButton
import io.loadify.core.ui.components.ListThumbnail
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

/** Get screen. Stateless. */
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
    ) {
        Row(Modifier.height(LoadifyDimens.HeaderHeight), verticalAlignment = Alignment.CenterVertically) {
            LoadifyWordmark()
        }
        // Short windows (landscape phones): a one-line headline keeps the link field on screen.
        val compactHeight = with(LocalDensity.current) {
            LocalWindowInfo.current.containerSize.height.toDp() < COMPACT_HEIGHT
        }
        Text(
            if (compactHeight) "Paste a link. Keep what you find." else "Paste a link.\nKeep what\nyou find.",
            style = if (compactHeight) LoadifyTheme.type.headline else LoadifyTheme.type.display,
            color = LoadifyColors.OnSurface,
            modifier = Modifier.padding(top = if (compactHeight) 8.dp else 32.dp).semantics { heading() },
        )
        Text(
            "Video, audio, playlists, from most sites yt-dlp can read.",
            style = LoadifyTheme.type.caption.copy(fontSize = 14.sp),
            color = LoadifyColors.Muted,
            modifier = Modifier.padding(top = 16.dp, bottom = 28.dp),
        )
        LoadifyField(
            state = input,
            label = "Media link",
            placeholder = "https://",
            leadingIcon = LoadifyIcon.Link,
            error = if (state.showInvalid) "That doesn't look like a web link." else null,
            imeAction = ImeAction.Go,
            keyboardType = KeyboardType.Uri,
            onImeAction = onAnalyze,
            trailing = { PasteButton("Paste", "Paste link from clipboard", onClick = onPaste) },
        )
        ClipboardLine(state.clipboardLink, onUseClipboard)
        PrimaryButton(
            text = if (state.linkCount > 1) "Analyze ${state.linkCount} links" else "Analyze",
            onClick = onAnalyze,
            enabled = state.linkCount > 0,
            trailingIcon = LoadifyIcon.ArrowRight,
        )
        CapabilityTiles(Modifier.padding(top = 20.dp))
        if (state.recent.isNotEmpty()) {
            SectionLabel("Recently kept", Modifier.padding(top = 4.dp))
            state.recent.forEach { item ->
                MediaRow(
                    title = item.title,
                    meta = item.meta,
                    onClick = { onOpenRecent(item) },
                    thumbnail = {
                        ListThumbnail(item.thumbnailUrl, if (item.isAudio) LoadifyIcon.Music else LoadifyIcon.Video)
                    },
                )
            }
        }
    }
}

/** "Link on clipboard: youtu.be/Ab3kQ9 · Use it" (12 dp above, 20 dp below), or the same gap. */
@Composable
private fun ClipboardLine(label: String?, onUse: () -> Unit) {
    if (label == null) {
        Spacer(Modifier.height(20.dp))
        return
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        LoadifyIconView(
            LoadifyIcon.Link,
            contentDescription = null,
            size = LoadifyDimens.IconSmall,
            tint = LoadifyColors.Muted,
        )
        Text(
            "Link on clipboard: $label",
            style = LoadifyTheme.type.caption,
            color = LoadifyColors.Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        GhostButton("Use it", onClick = onUse, accent = true)
    }
}

/** The four "what it can do" tiles under Analyze. Decorative. */
@Composable
private fun CapabilityTiles(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            LoadifyIcon.Video to "Video",
            LoadifyIcon.Music to "Audio",
            LoadifyIcon.List to "Playlists",
            LoadifyIcon.Captions to "Subtitles",
        ).forEach { (icon, label) ->
            Column(
                Modifier
                    .weight(1f)
                    .background(LoadifyColors.Surface, LoadifyShapes.Card)
                    .border(LoadifyDimens.Hairline, LoadifyColors.Outline, LoadifyShapes.Card)
                    .padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LoadifyIconView(icon, contentDescription = null, tint = LoadifyColors.PurpleText)
                // One line at any font scale: shrinks instead of breaking mid-word (manual test M22).
                BasicText(
                    label,
                    style = LoadifyTheme.type.caption.copy(fontSize = 12.sp, color = LoadifyColors.Muted),
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp),
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Preview(widthDp = 390, heightDp = 844, showBackground = true, backgroundColor = 0xFF0B0A0E)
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
