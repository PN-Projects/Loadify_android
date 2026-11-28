package io.loadify.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyTheme

/**
 * 44 dp flow-screen top row (Analyzing: "× Cancel"; Options: "‹ Back" + host on the right). The
 * ghost button's own padding is pulled back so its icon aligns with the 24 dp screen edge, as in
 * the reference (`padding-left: 0`).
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
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        GhostButton(
            label,
            onClick = onClick,
            icon = icon,
            iconSize = LoadifyDimens.IconSmall,
            modifier = Modifier.offset(x = (-8).dp),
        )
        trailingText?.let {
            Text(
                it,
                style = LoadifyTheme.type.caption,
                color = LoadifyColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}
