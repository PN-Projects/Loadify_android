package io.loadify.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.icons.LoadifyIconView
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyShapes
import io.loadify.core.ui.theme.LoadifyTheme

private val SECONDARY_HEIGHT = 56.dp
private val HELP_RING = 32.dp

/**
 * The one main action on a screen: 64 dp pill, full width, Accent fill, pressed AccentPressed,
 * disabled SurfaceHigh/Muted. [confirmHaptic] adds the light CONFIRM haptic (Download only).
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: LoadifyIcon? = null,
    trailingIcon: LoadifyIcon? = null,
    confirmHaptic: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptics = LocalHapticFeedback.current
    val (container, content) = when {
        !enabled -> LoadifyColors.SurfaceHigh to LoadifyColors.Muted
        pressed -> LoadifyColors.AccentPressed to LoadifyColors.OnAccentPressed
        else -> LoadifyColors.Accent to LoadifyColors.OnAccent
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = LoadifyDimens.PrimaryButtonHeight)
            .clip(LoadifyShapes.Button)
            .background(container)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
            ) {
                if (confirmHaptic) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onClick()
            }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides content) {
            leadingIcon?.let { LoadifyIconView(it, contentDescription = null) }
            Text(
                text,
                style = LoadifyTheme.type.button,
                color = content,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            trailingIcon?.let { LoadifyIconView(it, contentDescription = null) }
        }
    }
}

/**
 * Full-width second choice under a [PrimaryButton]: 56 dp pill on SurfaceHigh. [danger] draws it
 * as an Error outline instead (destructive choices such as "Stop and delete").
 */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: LoadifyIcon? = null,
    danger: Boolean = false,
) {
    val content = when {
        !enabled -> LoadifyColors.Muted
        danger -> LoadifyColors.Error
        else -> LoadifyColors.OnSurface
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = SECONDARY_HEIGHT)
            .clip(LoadifyShapes.Button)
            .then(
                if (danger) {
                    Modifier.border(2.dp, LoadifyColors.Error, LoadifyShapes.Button)
                } else {
                    Modifier.background(LoadifyColors.SurfaceHigh)
                },
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leadingIcon?.let { LoadifyIconView(it, contentDescription = null, tint = content) }
        Text(
            text,
            style = LoadifyTheme.type.button.copy(fontSize = LoadifyTheme.type.bodyStrong.fontSize),
            color = content,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Small labelled action: a 48 dp SurfaceHigh pill with bold text and an optional leading icon.
 * [accent] marks the preferred one of a group with an OnSurface fill ("Resume", "Retry").
 * Icon-only use requires [contentDescription] and has no fill.
 */
@Composable
fun GhostButton(
    text: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: LoadifyIcon? = null,
    accent: Boolean = false,
    enabled: Boolean = true,
    contentDescription: String? = null,
    iconSize: Dp = LoadifyDimens.IconSmall,
) {
    val filled = text != null
    val emphasised = filled && accent && enabled
    val color = when {
        !enabled -> LoadifyColors.OutlineStrong
        emphasised -> LoadifyColors.Ink
        else -> LoadifyColors.OnSurface
    }
    val container = when {
        emphasised -> LoadifyColors.OnSurface
        filled -> LoadifyColors.SurfaceHigh
        else -> Color.Transparent
    }
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = LoadifyDimens.GhostButtonHeight)
            .clip(LoadifyShapes.Paste)
            .background(container)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = if (filled) 16.dp else 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { LoadifyIconView(it, contentDescription = null, size = iconSize, tint = color) }
        text?.let {
            Text(it, style = LoadifyTheme.type.ghost, color = color, maxLines = 1)
        }
    }
}

/** The field's inline "Paste" action: SurfaceHigh pill with the clipboard icon. */
@Composable
fun PasteButton(text: String, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    GhostButton(
        text,
        onClick = onClick,
        modifier = modifier,
        icon = LoadifyIcon.Clipboard,
        contentDescription = contentDescription,
    )
}

/**
 * Opens the practice guide. Provided once at the app root; headers show [HelpButton] only when
 * it is set, so previews and the gallery need no wiring.
 */
val LocalOnHelp = staticCompositionLocalOf<(() -> Unit)?> { null }

/** "? Help" pill for the top-right corner of every screen. Renders nothing without [LocalOnHelp]. */
@Composable
fun HelpButton(modifier: Modifier = Modifier) {
    val onHelp = LocalOnHelp.current ?: return
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = LoadifyDimens.GhostButtonHeight)
            .clip(LoadifyShapes.Paste)
            .background(LoadifyColors.Surface)
            .clickable(role = Role.Button, onClickLabel = "Open the practice guide", onClick = onHelp)
            .padding(start = 6.dp, end = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(HELP_RING).border(2.dp, LoadifyColors.OnSurface, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("?", style = LoadifyTheme.type.ghost, color = LoadifyColors.OnSurface)
        }
        Text("Help", style = LoadifyTheme.type.ghost, color = LoadifyColors.OnSurface)
    }
}
