package io.loadify.feature.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.loadify.core.ui.components.GhostButton
import io.loadify.core.ui.components.Hairline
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
    "Instrument Serif, DM Sans" to "SIL Open Font License 1.1",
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
            "Loadify",
            style = LoadifyTheme.type.headline,
            color = LoadifyColors.OnSurface,
            modifier = Modifier.semantics {
                heading()
            },
        )
        Body("Version $appVersion · yt-dlp ${engineVersion ?: "not installed yet"}")

        SectionLabel("Your responsibility")
        Body(
            "Loadify is a general-purpose tool. Only download what you have the right to save: your own " +
                "content, openly licensed or public-domain works, or where the law and the site's terms allow it. " +
                "Loadify doesn't sign in to sites, doesn't break copy protection and doesn't bypass paywalls.",
        )

        SectionLabel("Privacy")
        Body(
            "No accounts, analytics, ads or crash reporting. History, settings and logs stay on this phone. " +
                "Loadify only connects to: the links you give it and the servers they lead to; GitHub, to " +
                "update the yt-dlp engine (you can turn that off); and the thumbnails of items you open.",
        )

        SectionLabel("Background downloads")
        Body(
            "If downloads stop while the screen is off, your phone may be saving battery. Allow Loadify " +
                "to run in the background in its battery settings.",
        )
        GhostButton("Open app settings", onClick = onBatterySettings, icon = LoadifyIcon.ExternalLink, accent = true)

        SectionLabel("Open-source licenses")
        LICENSES.forEach { (name, license) ->
            Column(Modifier.padding(vertical = 10.dp)) {
                Text(name, style = LoadifyTheme.type.body, color = LoadifyColors.OnSurface)
                Text(license, style = LoadifyTheme.type.caption, color = LoadifyColors.Muted)
            }
            Hairline()
        }
    }
}

@Composable
private fun Body(text: String) {
    Text(
        text,
        style = LoadifyTheme.type.body,
        color = LoadifyColors.Muted,
        modifier = Modifier.padding(vertical = 4.dp),
    )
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
