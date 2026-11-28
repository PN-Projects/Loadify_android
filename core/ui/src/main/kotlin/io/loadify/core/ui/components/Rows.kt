package io.loadify.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.icons.LoadifyIconView
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyShapes
import io.loadify.core.ui.theme.LoadifyTheme

private val VALUE_MAX_WIDTH = 160.dp

/** 1 dp Outline divider: hairlines instead of boxes. */
@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(LoadifyDimens.Hairline).background(LoadifyColors.Outline))
}

/** Uppercase section label: 12 sp, +0.08 em, Muted, 20 dp above / 4 dp below. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = LoadifyTheme.type.label,
        color = LoadifyColors.Muted,
        modifier = modifier.padding(top = 20.dp, bottom = 4.dp),
    )
}

/** Quality badge (4K / FHD / HD / SD): 10 sp PurpleText in a 1 dp OutlineStrong box. */
@Composable
fun QualityBadge(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = LoadifyTheme.type.badge,
        color = LoadifyColors.PurpleText,
        modifier = modifier
            .border(LoadifyDimens.Hairline, LoadifyColors.OutlineStrong, LoadifyShapes.Badge)
            .padding(horizontal = 5.dp),
    )
}

/**
 * Selectable quality row: 18 dp radio ring (selected: Magenta ring + 8 dp dot),
 * label + muted container + badge, size right-aligned; selected background SelectedTint.
 */
@Composable
fun QualityRow(
    label: String,
    container: String,
    size: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    detail: String? = null,
) {
    val background by animateColorAsState(
        if (selected) LoadifyColors.SelectedTint else LoadifyColors.Ink,
        label = "row",
    )
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = LoadifyDimens.MinTouch)
                .background(background)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(vertical = 10.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RadioRing(selected)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, style = LoadifyTheme.type.body, color = LoadifyColors.OnSurface)
                    Spacer(Modifier.width(6.dp))
                    Text(container, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted)
                    badge?.let {
                        Spacer(Modifier.width(6.dp))
                        QualityBadge(it)
                    }
                }
                detail?.takeIf {
                    it.isNotBlank()
                }?.let { Text(it, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted) }
            }
            Text(size, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted)
        }
        Hairline()
    }
}

@Composable
private fun RadioRing(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(LoadifyDimens.RadioSize)
            .border(1.5.dp, if (selected) LoadifyColors.Magenta else LoadifyColors.OutlineStrong, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Box(Modifier.size(LoadifyDimens.RadioDot).background(LoadifyColors.Magenta, CircleShape))
    }
}

/** 44×26 toggle: off = Outline track + Muted knob, on = Magenta track + Ink knob. Visual only. */
@Composable
fun LoadifyToggle(checked: Boolean, modifier: Modifier = Modifier) {
    val track by animateColorAsState(if (checked) LoadifyColors.Magenta else LoadifyColors.Outline, label = "track")
    val knob by animateColorAsState(if (checked) LoadifyColors.Ink else LoadifyColors.Muted, label = "knob")
    val offset by animateDpAsState(if (checked) 21.dp else 3.dp, label = "offset")
    Box(
        modifier
            .size(LoadifyDimens.ToggleWidth, LoadifyDimens.ToggleHeight)
            .clip(LoadifyShapes.Toggle)
            .background(track),
        contentAlignment = Alignment.CenterStart,
    ) {
        // Lambda offset: the animated value is read during layout only (no recomposition per frame).
        Box(
            Modifier.offset {
                IntOffset(offset.roundToPx(), 0)
            }.size(LoadifyDimens.ToggleKnob).background(knob, CircleShape),
        )
    }
}

/** Settings-style row skeleton: PurpleText icon, title + optional subtitle, trailing content. */
@Composable
private fun SettingRowLayout(
    icon: LoadifyIcon,
    title: String,
    subtitle: String?,
    modifier: Modifier,
    trailing: @Composable RowScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = LoadifyDimens.MinTouch)
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LoadifyIconView(icon, contentDescription = null, tint = LoadifyColors.PurpleText)
            Column(Modifier.weight(1f)) {
                Text(title, style = LoadifyTheme.type.body, color = LoadifyColors.OnSurface)
                subtitle?.let { Text(it, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted) }
            }
            trailing()
        }
        Hairline()
    }
}

/** Toggle row; the whole row is the switch target (Role.Switch). */
@Composable
fun LoadifyToggleRow(
    icon: LoadifyIcon,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    SettingRowLayout(
        icon = icon,
        title = title,
        subtitle = subtitle,
        modifier = modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
    ) { LoadifyToggle(checked) }
}

/** Navigating row: value in Muted with a chevron. */
@Composable
fun SettingRow(
    icon: LoadifyIcon,
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    SettingRowLayout(icon, title, subtitle, modifier.clickable(role = Role.Button, onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            // Capped so the title keeps room at large font sizes (manual test M22, 200 % font).
            Text(
                value,
                style = LoadifyTheme.type.caption,
                color = LoadifyColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = VALUE_MAX_WIDTH),
            )
            LoadifyIconView(
                LoadifyIcon.ChevronRight,
                contentDescription = null,
                size = LoadifyDimens.IconSmall,
                tint = LoadifyColors.Muted,
            )
        }
    }
}

/**
 * List row (History, Waiting, Recently kept): 56 dp thumbnail slot, one-line title, muted meta,
 * trailing action slot, hairline below.
 */
@Composable
fun MediaRow(
    title: String,
    meta: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    metaColor: androidx.compose.ui.graphics.Color = LoadifyColors.Muted,
    thumbnail: @Composable () -> Unit,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            thumbnail()
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = LoadifyTheme.type.body,
                    color = LoadifyColors.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    meta,
                    style = LoadifyTheme.type.caption,
                    color = metaColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            trailing()
        }
        Hairline()
    }
}

/**
 * Radio list row for pickers and sheets (Save location, Settings pickers): radio ring, title,
 * optional muted subtitle; the whole row is the target (Role.RadioButton).
 */
@Composable
fun RadioRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = LoadifyDimens.MinTouch)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RadioRing(selected)
            Column(Modifier.weight(1f)) {
                Text(title, style = LoadifyTheme.type.body, color = LoadifyColors.OnSurface)
                subtitle?.let { Text(it, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted) }
            }
        }
        Hairline()
    }
}

/** 20 dp checkbox: Magenta fill with an Ink check when on, OutlineStrong ring when off. Visual only. */
@Composable
fun LoadifyCheckbox(checked: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(LoadifyDimens.Icon)
            .clip(LoadifyShapes.Badge)
            .background(if (checked) LoadifyColors.Magenta else LoadifyColors.Ink)
            .border(1.5.dp, if (checked) LoadifyColors.Magenta else LoadifyColors.OutlineStrong, LoadifyShapes.Badge),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            LoadifyIconView(LoadifyIcon.Check, contentDescription = null, size = 14.dp, tint = LoadifyColors.Ink)
        }
    }
}

/**
 * Multi-select list row (Playlist picker): checkbox, 56 dp thumbnail, one-line title and muted
 * meta. The whole row toggles (Role.Checkbox).
 */
@Composable
fun CheckRow(
    title: String,
    meta: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    thumbnail: @Composable () -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LoadifyCheckbox(checked)
            thumbnail()
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = LoadifyTheme.type.body,
                    color = LoadifyColors.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(meta, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted, maxLines = 1)
            }
        }
        Hairline()
    }
}
