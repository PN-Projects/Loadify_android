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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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

private val VALUE_MAX_WIDTH = 150.dp
private val ROW_MIN_HEIGHT = 68.dp
private val CHECKBOX_SIZE = 30.dp
private val MEDIA_ROW_SHAPE = RoundedCornerShape(20.dp)
private val TOGGLE_OFF = 5.dp
private val TOGGLE_ON = 29.dp

/** 1 dp Outline divider between rows that share a card or sheet. */
@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(LoadifyDimens.Hairline).background(LoadifyColors.Outline))
}

/** Section label in plain sentence case: 16 sp bold, Muted, 20 dp above / 8 dp below. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = LoadifyTheme.type.label,
        color = LoadifyColors.Muted,
        modifier = modifier.padding(top = 20.dp, bottom = 8.dp),
    )
}

/** Quality badge (4K / FHD / HD / SD): bold Muted text in a 1 dp OutlineStrong box. */
@Composable
fun QualityBadge(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = LoadifyTheme.type.badge,
        color = LoadifyColors.Muted,
        modifier = modifier
            .border(LoadifyDimens.Hairline, LoadifyColors.OutlineStrong, LoadifyShapes.Badge)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/**
 * Selectable quality row: its own Surface block with a 26 dp radio, a bold name, one muted line
 * of detail and the file size in bold on the right. Selected = 3 dp OnSurface ring and a ticked radio.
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
    Row(
        modifier = modifier
            .padding(bottom = 8.dp)
            .fillMaxWidth()
            .defaultMinSize(minHeight = ROW_MIN_HEIGHT)
            .clip(LoadifyShapes.Row)
            .background(LoadifyColors.Surface)
            .then(if (selected) Modifier.border(3.dp, LoadifyColors.OnSurface, LoadifyShapes.Row) else Modifier)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioRing(selected)
        Column(Modifier.weight(1f)) {
            Text(label, style = LoadifyTheme.type.bodyStrong, color = LoadifyColors.OnSurface)
            Text(
                listOfNotNull(container, badge, detail?.takeIf { it.isNotBlank() }).joinToString(" · "),
                style = LoadifyTheme.type.caption,
                color = LoadifyColors.Muted,
            )
        }
        Text(size, style = LoadifyTheme.type.bodyStrong, color = LoadifyColors.OnSurface)
    }
}

@Composable
private fun RadioRing(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(LoadifyDimens.RadioSize)
            .then(
                if (selected) {
                    Modifier.background(LoadifyColors.OnSurface, CircleShape)
                } else {
                    Modifier.border(2.5.dp, LoadifyColors.OnSurface, CircleShape)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            LoadifyIconView(
                LoadifyIcon.Check,
                contentDescription = null,
                size = LoadifyDimens.RadioDot,
                tint = LoadifyColors.Ink,
            )
        }
    }
}

/** 56×32 toggle: off = Muted ring + Muted knob, on = OnSurface track + Ink knob. Visual only. */
@Composable
fun LoadifyToggle(checked: Boolean, modifier: Modifier = Modifier) {
    val track by animateColorAsState(if (checked) LoadifyColors.OnSurface else LoadifyColors.Ink, label = "track")
    val knob by animateColorAsState(if (checked) LoadifyColors.Ink else LoadifyColors.Muted, label = "knob")
    val offset by animateDpAsState(if (checked) TOGGLE_ON else TOGGLE_OFF, label = "offset")
    Box(
        modifier
            .size(LoadifyDimens.ToggleWidth, LoadifyDimens.ToggleHeight)
            .clip(LoadifyShapes.Toggle)
            .background(track)
            .border(2.dp, if (checked) LoadifyColors.OnSurface else LoadifyColors.Muted, LoadifyShapes.Toggle),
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

/** Settings-style row skeleton: icon, bold title + optional muted subtitle, trailing content. */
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
                .defaultMinSize(minHeight = ROW_MIN_HEIGHT)
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            LoadifyIconView(icon, contentDescription = null, tint = LoadifyColors.OnSurface)
            Column(Modifier.weight(1f)) {
                Text(title, style = LoadifyTheme.type.bodyStrong, color = LoadifyColors.OnSurface)
                subtitle?.let { Text(it, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted) }
            }
            trailing()
        }
        Hairline()
    }
}

/** Toggle row; the whole row is the switch target (Role.Switch). The state is also spelled out. */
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
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (checked) "On" else "Off", style = LoadifyTheme.type.ghost, color = LoadifyColors.OnSurface)
            LoadifyToggle(checked)
        }
    }
}

/** Navigating row: current value in Muted with a chevron. */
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
                tint = LoadifyColors.OnSurface,
            )
        }
    }
}

/**
 * List row (Saved, Waiting, Last saved): its own Surface block with a 64 dp thumbnail slot, a
 * bold title on up to two lines, muted meta and a trailing action slot.
 */
@Composable
fun MediaRow(
    title: String,
    meta: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    metaColor: Color = LoadifyColors.Muted,
    thumbnail: @Composable () -> Unit,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .padding(bottom = 8.dp)
            .fillMaxWidth()
            .clip(MEDIA_ROW_SHAPE)
            .background(LoadifyColors.Surface)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        thumbnail()
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = LoadifyTheme.type.bodyStrong,
                color = LoadifyColors.OnSurface,
                maxLines = 2,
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
}

/**
 * Radio list row for pickers and sheets (Save location, Settings pickers): radio, bold title,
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
                .defaultMinSize(minHeight = ROW_MIN_HEIGHT)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            RadioRing(selected)
            Column(Modifier.weight(1f)) {
                Text(title, style = LoadifyTheme.type.bodyStrong, color = LoadifyColors.OnSurface)
                subtitle?.let { Text(it, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted) }
            }
        }
        Hairline()
    }
}

/** 30 dp tick box: OnSurface fill with an Ink tick when on, OnSurface ring when off. Visual only. */
@Composable
fun LoadifyCheckbox(checked: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(CHECKBOX_SIZE)
            .clip(LoadifyShapes.Badge)
            .then(
                if (checked) {
                    Modifier.background(LoadifyColors.OnSurface)
                } else {
                    Modifier.border(2.5.dp, LoadifyColors.OnSurface, LoadifyShapes.Badge)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            LoadifyIconView(LoadifyIcon.Check, contentDescription = null, size = 20.dp, tint = LoadifyColors.Ink)
        }
    }
}

/**
 * Multi-select list row (Playlist picker): tick box, thumbnail, bold title on up to two lines and
 * muted meta. The whole row toggles (Role.Checkbox).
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
                .defaultMinSize(minHeight = ROW_MIN_HEIGHT)
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            LoadifyCheckbox(checked)
            thumbnail()
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = LoadifyTheme.type.bodyStrong,
                    color = LoadifyColors.OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(meta, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted, maxLines = 1)
            }
        }
        Hairline()
    }
}
