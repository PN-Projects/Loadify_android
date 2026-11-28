package io.loadify.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

/**
 * Primary action: 52 dp, full width, Magenta fill, pressed DarkMagenta, disabled
 * SurfaceHigh/Muted. At most one per screen. [confirmHaptic] adds the light CONFIRM haptic
 * (used for Download only).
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
        pressed -> LoadifyColors.DarkMagenta to LoadifyColors.OnDarkMagenta
        else -> LoadifyColors.Magenta to LoadifyColors.OnMagenta
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(LoadifyDimens.PrimaryButtonHeight)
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
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides content) {
            leadingIcon?.let { LoadifyIconView(it, contentDescription = null) }
            Text(
                text,
                style = LoadifyTheme.type.button,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            trailingIcon?.let { LoadifyIconView(it, contentDescription = null) }
        }
    }
}

/**
 * Quiet text action: 44 dp visual, ≥ 48 dp touch target, Muted (or Magenta when [accent]),
 * optional 16 dp leading icon. Icon-only use requires [contentDescription].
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
    val color = when {
        !enabled -> LoadifyColors.OutlineStrong
        accent -> LoadifyColors.Magenta
        else -> LoadifyColors.Muted
    }
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = LoadifyDimens.GhostButtonHeight)
            .clip(LoadifyShapes.Paste)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .then(
                if (contentDescription !=
                    null
                ) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { LoadifyIconView(it, contentDescription = null, size = iconSize, tint = color) }
        text?.let { Text(it, style = LoadifyTheme.type.ghost, color = color, maxLines = 1) }
    }
}

/** The field's inline "Paste" action: outlined 1 dp Magenta, radius 10. */
@Composable
fun PasteButton(text: String, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(LoadifyShapes.Paste)
            .border(BorderStroke(LoadifyDimens.Hairline, LoadifyColors.Magenta), LoadifyShapes.Paste)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LoadifyIconView(
            LoadifyIcon.Clipboard,
            contentDescription = null,
            size = LoadifyDimens.IconSmall,
            tint = LoadifyColors.Magenta,
        )
        Text(text, style = LoadifyTheme.type.ghost, color = LoadifyColors.Magenta)
    }
}
