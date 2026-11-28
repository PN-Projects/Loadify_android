package io.loadify.core.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.icons.LoadifyIconView
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyShapes
import io.loadify.core.ui.theme.LoadifyTheme

/** Pill chip: 1 dp Outline, 13 sp Muted; selected = Magenta border and text. */
@Composable
fun LoadifyChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: LoadifyIcon? = null,
    role: Role = Role.RadioButton,
) {
    val color = if (selected) LoadifyColors.Magenta else LoadifyColors.Muted
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(LoadifyShapes.Chip)
            .border(
                LoadifyDimens.Hairline,
                if (selected) LoadifyColors.Magenta else LoadifyColors.Outline,
                LoadifyShapes.Chip,
            )
            .selectable(selected = selected, role = role, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { LoadifyIconView(it, contentDescription = null, size = LoadifyDimens.IconSmall, tint = color) }
        Text(text, style = LoadifyTheme.type.caption, color = color)
    }
}

@Immutable
data class ChipItem(val text: String, val icon: LoadifyIcon? = null)

/** Single-select chip row (Video · Audio · Subtitles; All · Video · Audio · Failed). */
@Composable
fun SegmentedChips(
    items: List<ChipItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, item ->
            LoadifyChip(item.text, selected = i == selectedIndex, onClick = { onSelect(i) }, icon = item.icon)
        }
    }
}
