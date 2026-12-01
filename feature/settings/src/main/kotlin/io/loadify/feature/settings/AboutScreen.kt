package io.loadify.feature.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.loadify.core.ui.components.GhostButton
import io.loadify.core.ui.components.Hairline
import io.loadify.core.ui.components.LoadifyCard
import io.loadify.core.ui.components.RowGroup
import io.loadify.core.ui.components.SectionLabel
import io.loadify.core.ui.components.TopBar
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyDimens
import io.loadify.core.ui.theme.LoadifyTheme

/** Open-source components shipped in the app and their licences. */
private val LICENSES = listOf(
    "yt-dlp" to "The Unlicense",
    "youtubedl-android" to "GPL-3.0",
    "FFmpeg" to "LGPL-2.1+ / GPL-2.0+ (as built by youtubedl-android)",
    "aria2" to "GPL-2.0+",
    "Python" to "PSF License",
    "QuickJS" to "MIT",
    "Bricolage Grotesque, Figtree" to "SIL Open Font License 1.1",
    "AndroidX, Jetpack Compose, Room, Hilt, Dagger" to "Apache-2.0",
    "Kotlin, kotlinx.coroutines, kotlinx.serialization" to "Apache-2.0",
    "OkHttp, Coil" to "Apache-2.0",
)

@Composable
internal fun AboutRoute(
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val version = remember(context) { appVersion(context) }
    AboutScreen(
        appVersion = version,
        engineVersion = state.engineVersion,
        onBack = onBack,
        onBatterySettings = {
            if (!openAppDetails(context)) onMessage("Open your phone's battery settings for Loadify.")
        },
    )
}

/** About: version, engine, licences, responsibility notice, network list, battery note. */
@Composable
internal fun AboutScreen(
    appVersion: String,
    engineVersion: String?,
    onBack: () -> Unit,
    onBatterySettings: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = LoadifyDimens.ScreenPadding)
            .padding(top = LoadifyDimens.TopPadding)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
    ) {
        TopBar("Back", LoadifyIcon.ChevronLeft, onBack)
        Text(
            "loadify",
            style = LoadifyTheme.type.display,
            color = LoadifyColors.OnSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp).semantics { heading() },
        )
        Text(
            "Version $appVersion · yt-dlp ${engineVersion ?: "not installed yet"}",
            style = LoadifyTheme.type.caption,
            color = LoadifyColors.Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 20.dp),
        )
        Note(
            "Only save what you're allowed to",
            "Your own videos, free-to-share ones, or where the law and the site's terms allow it. " +
                "Loadify doesn't sign in to sites, doesn't break copy protection and doesn't get around paywalls.",
        )
        Note(
            "Private",
            "No account, no ads, no tracking, no crash reports. Your list, settings and logs stay on this " +
                "phone. Loadify only connects to the links you give it, to GitHub to update site support " +
                "and to check for Loadify updates (you can turn both off), and to fetch thumbnails.",
        )
        Note(
            "Downloads stop when the screen is off?",
            "Your phone may be saving battery. Let Loadify run in the background in its battery settings.",
        ) { GhostButton("Open battery settings", onClick = onBatterySettings, icon = LoadifyIcon.ExternalLink) }

        SectionLabel("Open-source licences")
        RowGroup {
            LICENSES.forEach { (name, license) ->
                Column(Modifier.padding(vertical = 12.dp)) {
                    Text(name, style = LoadifyTheme.type.bodyStrong, color = LoadifyColors.OnSurface)
                    Text(license, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted)
                }
                Hairline()
            }
        }
    }
}

/** One titled paragraph in its own card, with an optional action underneath. */
@Composable
private fun Note(title: String, text: String, action: (@Composable () -> Unit)? = null) {
    LoadifyCard(Modifier.padding(bottom = 12.dp)) {
        Text(title, style = LoadifyTheme.type.bodyStrong, color = LoadifyColors.OnSurface)
        Text(text, style = LoadifyTheme.type.body, color = LoadifyColors.Muted, modifier = Modifier.padding(top = 4.dp))
        if (action != null) {
            Column(Modifier.padding(top = 12.dp)) { action() }
        }
    }
}

private fun appVersion(context: Context): String =
    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"

/** App details page (battery options live there). No battery-exemption permission is requested. */
private fun openAppDetails(context: Context): Boolean = try {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
    )
    true
} catch (_: ActivityNotFoundException) {
    false
}
