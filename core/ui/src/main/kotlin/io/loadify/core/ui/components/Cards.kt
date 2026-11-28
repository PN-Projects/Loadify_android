package io.loadify.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.icons.LoadifyIconView
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyShapes
import io.loadify.core.ui.theme.LoadifyTheme

/** Card = Surface + 1 dp Outline border, radius 16, no shadow. */
@Composable
fun LoadifyCard(modifier: Modifier = Modifier, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(LoadifyColors.Surface, LoadifyShapes.Card)
            .border(LoadifyDimens.Hairline, LoadifyColors.Outline, LoadifyShapes.Card)
            .padding(padding),
        content = content,
    )
}

/**
 * Active-screen card. While post-processing the meta line turns PurpleText with the
 * layers icon and the bar turns Purple; the footer shows "62% · 8.4 MB/s" / "0:11 left".
 *
 * @param statusLine replaces the meta line (e.g. "Merging audio and video", "Waiting for Wi-Fi").
 * @param progress 0..1, or null for indeterminate.
 */
@Composable
fun DownloadCard(
    title: String,
    meta: String,
    progress: Float?,
    modifier: Modifier = Modifier,
    postProcessing: Boolean = false,
    statusLine: String? = null,
    speedLine: String? = null,
    etaLine: String? = null,
    statusIsError: Boolean = false,
    thumbnail: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    LoadifyCard(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            thumbnail()
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = LoadifyTheme.type.body,
                    color = LoadifyColors.OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (postProcessing && statusLine != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LoadifyIconView(
                            LoadifyIcon.Layers,
                            contentDescription = null,
                            size = LoadifyDimens.IconSmall,
                            tint = LoadifyColors.PurpleText,
                        )
                        Text(statusLine, style = LoadifyTheme.type.caption, color = LoadifyColors.PurpleText)
                    }
                } else if (statusIsError && statusLine != null) {
                    // Icon + text: colour is never the only signal.
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LoadifyIconView(
                            LoadifyIcon.Alert,
                            contentDescription = null,
                            size = LoadifyDimens.IconSmall,
                            tint = LoadifyColors.Error,
                        )
                        Text(statusLine, style = LoadifyTheme.type.caption, color = LoadifyColors.Error)
                    }
                } else {
                    Text(statusLine ?: meta, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted)
                }
            }
        }
        HairlineProgress(
            progress = progress,
            color = if (postProcessing) LoadifyColors.Purple else LoadifyColors.Magenta,
            modifier = Modifier.padding(top = 16.dp, bottom = if (speedLine != null || etaLine != null) 8.dp else 0.dp),
        )
        if (speedLine != null || etaLine != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LoadifyIconView(
                        LoadifyIcon.ArrowDownToLine,
                        contentDescription = null,
                        size = LoadifyDimens.IconSmall,
                        tint = LoadifyColors.Magenta,
                    )
                    Text(speedLine.orEmpty(), style = LoadifyTheme.type.caption, color = LoadifyColors.Muted)
                }
                etaLine?.let { Text(it, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted) }
            }
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), content = actions)
    }
}
