package io.loadify.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyTheme

/**
 * Flow-screen top row: a labelled "‹ Back" or "× Cancel" pill on the left, the Help pill on the
 * right, and an optional muted host name between them.
 */
@Composable
fun TopBar(
    label: String,
    icon: LoadifyIcon,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingText: String? = null,
) {
    Row(
        modifier.fillMaxWidth().defaultMinSize(minHeight = LoadifyDimens.HeaderHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LoadifyDimens.TopPadding),
    ) {
        GhostButton(label, onClick = onClick, icon = icon)
        Text(
            trailingText.orEmpty(),
            style = LoadifyTheme.type.caption,
            color = LoadifyColors.Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        HelpButton()
    }
}
