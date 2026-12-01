package io.loadify.core.update

import android.content.Intent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Updates Loadify itself from the project's GitHub Releases.
 *
 * Every downloaded APK must match the release's published SHA-256, carry this app's package name
 * and the release's versionCode, and be signed with the same key as the installed app before it
 * is handed to Android, which then asks the person to confirm. The releases page is always
 * available as the manual route.
 *
 * All commands return immediately; work runs in the application scope, so it survives screens
 * going away. Commands that don't fit the current [state] are ignored.
 */
interface AppUpdates {
    val state: StateFlow<UpdateState>

    /** A newer release the person should be asked about (automatic checks honour "Later"). */
    val prompts: Flow<AppRelease>

    /** Android's install confirmation; the foreground activity must start it. */
    val installConfirmations: Flow<Intent>

    /** The latest-release page on GitHub, for updating by hand. */
    val releasesPageUrl: String

    /** On app start: checks if automatic checks are on and the last one is a day old. */
    fun checkAutomatically()

    /** "Check for updates": checks now and always prompts if a release is found. */
    fun checkNow()

    /** Shows the prompt again for the release already found (Settings row tapped). No network. */
    fun reopenPrompt()

    /** Takes the next step towards installing the available release (permission, download, install). */
    fun update()

    /** "Later": no automatic prompt for this release for a few days. */
    fun later()

    /** Stops a download; the partial file is kept and resumed by the next [update]. */
    fun cancel()

    /** The activity resumed: continues after the person allowed installs or left the installer. */
    fun onAppResumed()

    /** The system screen where the person allows Loadify to install apps. */
    fun installPermissionSettings(): Intent
}
