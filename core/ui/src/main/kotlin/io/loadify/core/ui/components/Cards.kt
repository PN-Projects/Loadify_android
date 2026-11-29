package io.loadify.core.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.icons.LoadifyIconView
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyShapes
import io.loadify.core.ui.theme.LoadifyTheme

private const val PERCENT = 100

/** Card = flat Surface, radius 22, no border and no shadow. */
@Composable
fun LoadifyCard(modifier: Modifier = Modifier, padding: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(LoadifyColors.Surface, LoadifyShapes.Card)
            .padding(padding),
        content = content,
    )
}

/**
 * A card of setting-style rows. Each row draws a divider under itself; the group trims the last
 * one so the card does not end on a line.
 */
@Composable
fun RowGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    LoadifyCard(modifier, padding = 0.dp) {
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .clipToBounds()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val trimmed = (placeable.height - LoadifyDimens.Hairline.roundToPx()).coerceAtLeast(0)
                    layout(placeable.width, trimmed) { placeable.place(0, 0) }
                },
            content = content,
        )
    }
}

/**
 * One download: title, a very large percentage, a thick bar, one status line, and that download's
 * own actions underneath. The bar is Accent while downloading and OnSurface while post-processing.
 *
 * @param statusLine replaces the time-left line (e.g. "Merging audio and video", "Waiting for Wi-Fi").
 * @param progress 0..1, or null for indeterminate (no number is shown).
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
    actions: @Composable RowScope.() -> Unit = {},
) {
    LoadifyCard(modifier) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                title,
                style = LoadifyTheme.type.bodyStrong,
                color = LoadifyColors.OnSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            if (progress != null && !statusIsError) {
                Text(
                    "${(progress.coerceIn(0f, 1f) * PERCENT).toInt()}%",
                    style = LoadifyTheme.type.number,
                    color = LoadifyColors.OnSurface,
                    maxLines = 1,
                )
            }
            if (!statusIsError) {
                HairlineProgress(
                    progress = progress,
                    color = if (postProcessing) LoadifyColors.OnSurface else LoadifyColors.Accent,
                    height = LoadifyDimens.BigProgressHeight,
                )
            }
            if (statusIsError && statusLine != null) {
                // Icon + text: colour is never the only signal.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LoadifyIconView(LoadifyIcon.Alert, contentDescription = null, tint = LoadifyColors.Error)
                    Text(statusLine, style = LoadifyTheme.type.body, color = LoadifyColors.Error)
                }
            } else {
                Text(
                    statusLine ?: etaLine ?: meta,
                    style = LoadifyTheme.type.bodyStrong,
                    color = LoadifyColors.OnSurface,
                    textAlign = TextAlign.Center,
                )
            }
            val detail = listOfNotNull(meta.takeIf { statusLine != null || etaLine != null }, speedLine)
            if (detail.isNotEmpty()) {
                Text(
                    detail.joinToString(" · "),
                    style = LoadifyTheme.type.caption,
                    color = LoadifyColors.Muted,
                    textAlign = TextAlign.Center,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            content = actions,
        )
    }
}
