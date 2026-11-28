package io.loadify.core.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyTheme

/** The three save-location choices. */
enum class SaveChoice { DEFAULT, FOLDER, ASK }

/**
 * What the Save-location sheet shows. Labels arrive formatted; the sheet has no logic.
 *
 * @property folderLabel the picked folder, or null when none was picked yet.
 * @property freeSpace "12.4 GB free" for the selected location, or null when unknown.
 * @property folderError set when the saved folder's permission was lost ("Choose again").
 */
@Immutable
data class SaveLocationUi(
    val selected: SaveChoice,
    val defaultLabel: String,
    val folderLabel: String?,
    val freeSpace: String?,
    val folderError: String? = null,
)

/**
 * Save-location sheet: Default · Choose folder… · Ask every time, free space footer,
 * and an error banner with "Choose again" when a persisted folder became unusable.
 */
@Composable
fun SaveLocationSheet(
    state: SaveLocationUi,
    onSelectDefault: () -> Unit,
    onChooseFolder: () -> Unit,
    onSelectAsk: () -> Unit,
    onDismiss: () -> Unit,
) {
    LoadifyBottomSheet(onDismiss = onDismiss) {
        Text(
            "Save location",
            style = LoadifyTheme.type.title,
            color = LoadifyColors.OnSurface,
            modifier = Modifier.padding(bottom = 8.dp).semantics { heading() },
        )
        state.folderError?.let {
            ErrorBanner(
                title = "Folder unavailable",
                message = it,
                actionLabel = "Choose again",
                onAction = onChooseFolder,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        RadioRow(
            title = "Default",
            subtitle = state.defaultLabel,
            selected = state.selected == SaveChoice.DEFAULT,
            onClick = onSelectDefault,
        )
        RadioRow(
            title = "Choose folder…",
            subtitle = state.folderLabel,
            selected = state.selected == SaveChoice.FOLDER,
            onClick = onChooseFolder,
        )
        RadioRow(
            title = "Ask every time",
            subtitle = "Pick a folder for each download",
            selected = state.selected == SaveChoice.ASK,
            onClick = onSelectAsk,
        )
        state.freeSpace?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted)
        }
    }
}
