package io.loadify.core.ui.components

import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.icons.LoadifyIconView
import io.loadify.core.ui.icons.LoadifyIllustration
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyShapes
import io.loadify.core.ui.theme.LoadifyTheme

/** Empty state: ~120 dp line illustration, serif title, muted body, optional action. */
@Composable
fun EmptyState(
    illustration: LoadifyIllustration,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Image(painterResource(illustration.res), contentDescription = null, modifier = Modifier.size(120.dp))
        Text(title, style = LoadifyTheme.type.title, color = LoadifyColors.OnSurface, textAlign = TextAlign.Center)
        body?.let {
            Text(it, style = LoadifyTheme.type.body, color = LoadifyColors.Muted, textAlign = TextAlign.Center)
        }
        action?.invoke()
    }
}

/**
 * Error banner: title, one sentence, optional suggested action and "Copy details".
 * Error colour always comes with the alert icon and text. Announced politely.
 */
@Composable
fun ErrorBanner(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    copyLabel: String? = null,
    onCopy: (() -> Unit)? = null,
) {
    Column(
        modifier
            .fillMaxWidth()
            .background(LoadifyColors.ErrorContainer, LoadifyShapes.Card)
            .border(LoadifyDimens.Hairline, LoadifyColors.Outline, LoadifyShapes.Card)
            .padding(16.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            LoadifyIconView(LoadifyIcon.Alert, contentDescription = null, tint = LoadifyColors.Error)
            Text(title, style = LoadifyTheme.type.bodyStrong, color = LoadifyColors.OnSurface)
        }
        Text(message, style = LoadifyTheme.type.body, color = LoadifyColors.OnSurface)
        if (actionLabel != null || copyLabel != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (actionLabel != null && onAction != null) GhostButton(actionLabel, onAction, accent = true)
                if (copyLabel != null && onCopy != null) GhostButton(copyLabel, onCopy, icon = LoadifyIcon.Copy)
            }
        }
    }
}

/** Snackbar host styled with tokens: Surface, hairline border, Magenta action. */
@Composable
fun LoadifySnackbarHost(state: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(state, modifier) { data -> LoadifySnackbar(data) }
}

@Composable
private fun LoadifySnackbar(data: SnackbarData) {
    Row(
        Modifier
            .padding(horizontal = LoadifyDimens.ScreenPadding, vertical = 8.dp)
            .fillMaxWidth()
            .background(LoadifyColors.SurfaceHigh, LoadifyShapes.Button)
            .border(LoadifyDimens.Hairline, LoadifyColors.Outline, LoadifyShapes.Button)
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            data.visuals.message,
            style = LoadifyTheme.type.body,
            color = LoadifyColors.OnSurface,
            modifier = Modifier.weight(1f).padding(vertical = 10.dp),
        )
        data.visuals.actionLabel?.let { GhostButton(it, onClick = data::performAction, accent = true) }
    }
}

/** True when the user turned animations off. */
@Composable
fun rememberReducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}
