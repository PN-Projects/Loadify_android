package io.loadify.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.loadify.core.algo.progress.Formatters
import io.loadify.core.ui.components.ErrorBanner
import io.loadify.core.ui.components.GhostButton
import io.loadify.core.ui.components.HairlineProgress
import io.loadify.core.ui.components.LoadifyBottomSheet
import io.loadify.core.ui.components.LoadifyCard
import io.loadify.core.ui.components.PrimaryButton
import io.loadify.core.ui.icons.LoadifyIcon
import io.loadify.core.ui.theme.LoadifyColors
import io.loadify.core.ui.theme.LoadifyTheme
import io.loadify.core.update.AppRelease
import io.loadify.core.update.UpdateState

private const val MAX_HIGHLIGHTS = 5

/** What the update sheet can ask the app to do. */
internal data class AppUpdateSheetActions(
    val onUpdate: () -> Unit = {},
    val onLater: () -> Unit = {},
    val onHide: () -> Unit = {},
    val onCancel: () -> Unit = {},
    val onAllowInstalls: () -> Unit = {},
    val onOpenLink: (String) -> Unit = {},
)

/**
 * The update prompt. One sheet follows the whole pipeline (found, permission, download, check,
 * install, failure), and every state offers the GitHub page as the manual way to update, so the
 * person is never stuck. Renders nothing for states without a release.
 */
@Composable
internal fun AppUpdateSheet(state: UpdateState, currentVersion: String, actions: AppUpdateSheetActions) {
    val release = state.release ?: return
    // Closing while work is under way only hides the sheet; closing an offer means "Later".
    val busy = state is UpdateState.Downloading || state is UpdateState.Verifying ||
        state is UpdateState.ReadyToInstall || state is UpdateState.Installing
    LoadifyBottomSheet(onDismiss = if (busy) actions.onHide else actions.onLater) {
        Text(
            "Update available",
            style = LoadifyTheme.type.title,
            color = LoadifyColors.OnSurface,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            "Loadify ${release.version} · you have $currentVersion",
            style = LoadifyTheme.type.caption,
            color = LoadifyColors.Muted,
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
        )
        if (release.highlights.isNotEmpty()) WhatsNew(release.highlights)
        Column(Modifier.padding(top = 16.dp)) {
            when (state) {
                is UpdateState.Available -> Offer(release, actions)

                is UpdateState.NeedsInstallPermission -> NeedsPermission(actions)

                is UpdateState.Downloading -> Downloading(state, actions)

                is UpdateState.Verifying -> Working("Checking the download matches the published release…")

                is UpdateState.ReadyToInstall -> {
                    Body("Downloaded and checked.")
                    PrimaryButton("Install", onClick = actions.onUpdate, leadingIcon = LoadifyIcon.Download)
                }

                is UpdateState.Installing -> {
                    Body(
                        "Android will ask you to confirm. It then closes Loadify to finish; " +
                            "open it again from your home screen.",
                    )
                    GhostButton("Open the installer again", onClick = actions.onUpdate, icon = LoadifyIcon.Retry)
                }

                is UpdateState.Failed -> Failure(state, actions)

                UpdateState.Idle, UpdateState.Checking, is UpdateState.UpToDate -> Unit
            }
        }
        if (!(state is UpdateState.Available && release.apk == null)) GitHubLink(release, actions)
    }
}

@Composable
private fun WhatsNew(highlights: List<String>) {
    LoadifyCard {
        Text("What's new", style = LoadifyTheme.type.bodyStrong, color = LoadifyColors.OnSurface)
        highlights.take(MAX_HIGHLIGHTS).forEach { line ->
            Text(
                "• $line",
                style = LoadifyTheme.type.body,
                color = LoadifyColors.Muted,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun Offer(release: AppRelease, actions: AppUpdateSheetActions) {
    val apk = release.apk
    if (apk == null) {
        Body("This release has no ready-made download for this phone. You can still get it from GitHub.")
        PrimaryButton(
            "Open the release on GitHub",
            onClick = { actions.onOpenLink(release.pageUrl) },
            trailingIcon = LoadifyIcon.ExternalLink,
        )
        Caption(release.pageUrl)
        GhostButton("Later", onClick = actions.onLater, modifier = Modifier.padding(top = 8.dp))
        return
    }
    PrimaryButton("Update now", onClick = actions.onUpdate, leadingIcon = LoadifyIcon.Download)
    Caption("Downloads ${Formatters.bytes(apk.sizeBytes)} from GitHub. Use Wi-Fi if your data is limited.")
    GhostButton("Later", onClick = actions.onLater, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun NeedsPermission(actions: AppUpdateSheetActions) {
    Body(
        "Android needs your OK before Loadify can install its own updates. Tap below, turn on " +
            "\"Allow from this source\" for Loadify, then come back. The update continues by itself.",
    )
    PrimaryButton("Allow installs", onClick = actions.onAllowInstalls, trailingIcon = LoadifyIcon.ExternalLink)
    Body("Rather not? You can update by downloading the latest version from GitHub instead.")
}

@Composable
private fun Downloading(state: UpdateState.Downloading, actions: AppUpdateSheetActions) {
    HairlineProgress(state.percent / 100f)
    Caption("${state.percent}% · ${Formatters.bytes(state.downloadedBytes)} of ${Formatters.bytes(state.totalBytes)}")
    Body("You can keep using Loadify while this downloads.")
    GhostButton("Cancel download", onClick = actions.onCancel, icon = LoadifyIcon.X)
    GhostButton("Hide", onClick = actions.onHide, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun Working(text: String) {
    HairlineProgress(null)
    Caption(text)
}

@Composable
private fun Failure(state: UpdateState.Failed, actions: AppUpdateSheetActions) {
    ErrorBanner(state.error.title, state.error.message)
    if (state.error.retryable) {
        PrimaryButton(
            "Try again",
            onClick = actions.onUpdate,
            leadingIcon = LoadifyIcon.Retry,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

/** The manual route, with the address visible so it can be typed elsewhere too. */
@Composable
private fun GitHubLink(release: AppRelease, actions: AppUpdateSheetActions) {
    Column(Modifier.padding(top = 20.dp)) {
        GhostButton(
            "Download from GitHub instead",
            onClick = { actions.onOpenLink(release.pageUrl) },
            icon = LoadifyIcon.ExternalLink,
        )
        Caption(release.pageUrl)
    }
}

@Composable
private fun Body(text: String) {
    Text(
        text,
        style = LoadifyTheme.type.body,
        color = LoadifyColors.Muted,
        modifier = Modifier.padding(bottom = 12.dp),
    )
}

@Composable
private fun Caption(text: String) {
    Text(
        text,
        style = LoadifyTheme.type.caption,
        color = LoadifyColors.Muted,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Preview(widthDp = 390, showBackground = true, backgroundColor = 0xFF0D0D0C)
@Composable
private fun AppUpdateSheetPreview() {
    val release = AppRelease(
        version = "1.2.0",
        versionCode = 10_200,
        notes = "",
        highlights = listOf("Faster downloads", "Clearer error messages"),
        pageUrl = "https://github.com/PN-Projects/Loadify_android/releases/tag/v1.2.0",
        apk = null,
        checksumsUrl = null,
    )
    LoadifyTheme { AppUpdateSheet(UpdateState.Available(release), "1.0.1", AppUpdateSheetActions()) }
}
