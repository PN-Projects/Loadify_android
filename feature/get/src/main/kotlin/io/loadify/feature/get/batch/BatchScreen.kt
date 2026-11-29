package io.loadify.feature.get.batch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.loadify.core.model.media.QualityPreset
import io.loadify.core.ui.components.GhostButton
import io.loadify.core.ui.components.LoadifyChip
import io.loadify.core.ui.components.MediaRow
import io.loadify.core.ui.components.PrimaryButton
import io.loadify.core.ui.components.SectionLabel
import io.loadify.core.ui.components.Thumbnail
import io.loadify.core.ui.components.TopBar
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.platform.ObserveEffects
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyTheme
import kotlinx.collections.immutable.persistentListOf

@Composable
internal fun BatchRoute(onBack: () -> Unit, onQueued: (Int) -> Unit, viewModel: BatchViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ObserveEffects(viewModel.effect) { effect ->
        when (effect) {
            is BatchEffect.Queued -> onQueued(effect.count)
        }
    }
    BatchScreen(
        state = state,
        onBack = onBack,
        onPreset = viewModel::onPreset,
        onRemove = viewModel::onRemove,
        onQueueAll = viewModel::onQueueAll,
        onOpenActive = viewModel::onOpenActive,
    )
}

/** Batch review. */
@Composable
internal fun BatchScreen(
    state: BatchUiState,
    onBack: () -> Unit,
    onPreset: (QualityPreset) -> Unit,
    onRemove: (String) -> Unit,
    onQueueAll: () -> Unit,
    onOpenActive: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxSize().padding(
            horizontal = LoadifyDimens.ScreenPadding,
        ).padding(top = LoadifyDimens.TopPadding),
    ) {
        TopBar("Back", LoadifyIcon.ChevronLeft, onBack)
        LazyColumn(Modifier.weight(1f)) {
            item(key = "header") {
                Column {
                    Text(
                        "You pasted ${state.rows.size} links",
                        style = LoadifyTheme.type.title,
                        color = LoadifyColors.OnSurface,
                        modifier = Modifier.padding(top = 8.dp).semantics { heading() },
                    )
                    SectionLabel("Quality for all of them")
                    FlowRow(
                        Modifier.selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        QualityPreset.entries.forEach { preset ->
                            LoadifyChip(preset.label, preset == state.preset, onClick = { onPreset(preset) })
                        }
                    }
                    SectionLabel("Links")
                }
            }
            items(state.rows, key = { it.url }) { row ->
                MediaRow(
                    title = row.label,
                    meta = statusText(row),
                    metaColor = if (row.status == LinkStatus.FAILED) LoadifyColors.Error else LoadifyColors.Muted,
                    thumbnail = {
                        Thumbnail(
                            null,
                            if (row.status == LinkStatus.FAILED) LoadifyIcon.Alert else LoadifyIcon.Link,
                            Modifier.size(LoadifyDimens.ThumbList),
                            iconTint = if (row.status ==
                                LinkStatus.FAILED
                            ) {
                                LoadifyColors.Error
                            } else {
                                LoadifyColors.Muted
                            },
                        )
                    },
                ) {
                    if (!state.running && row.status != LinkStatus.QUEUED) {
                        GhostButton(null, onClick = {
                            onRemove(row.url)
                        }, icon = LoadifyIcon.X, contentDescription = "Remove ${row.label}")
                    }
                }
            }
        }
        val label = when {
            state.running -> "Checking links…"
            state.finished && state.queued > 0 -> "See downloads · ${state.queued} started"
            state.finished -> "Try again"
            else -> "Download all"
        }
        PrimaryButton(
            text = label,
            onClick = if (state.finished && state.queued > 0) onOpenActive else onQueueAll,
            enabled = !state.running && state.rows.isNotEmpty(),
            leadingIcon = LoadifyIcon.Download,
            modifier = Modifier.padding(top = 12.dp, bottom = 24.dp),
        )
    }
}

private fun statusText(row: BatchRow): String = when (row.status) {
    LinkStatus.WAITING -> "Waiting"
    LinkStatus.READING -> "Checking…"
    LinkStatus.QUEUED -> listOfNotNull("Started", row.detail).joinToString(" · ")
    LinkStatus.FAILED -> row.detail ?: "Can't save this one"
}

@Preview(widthDp = 390, heightDp = 844, showBackground = true, backgroundColor = 0xFF0D0D0C)
@Composable
private fun BatchPreview() {
    LoadifyTheme {
        BatchScreen(
            BatchUiState(
                rows = persistentListOf(
                    BatchRow("a", "youtu.be/Ab3kQ9", LinkStatus.QUEUED),
                    BatchRow("b", "vimeo.com/123", LinkStatus.FAILED, "Needs a login"),
                    BatchRow("c", "example.com/clip.mp4"),
                ),
            ),
            {},
            {},
            {},
            {},
            {},
        )
    }
}
