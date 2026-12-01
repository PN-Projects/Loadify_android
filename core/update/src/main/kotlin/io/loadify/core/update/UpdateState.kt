package io.loadify.core.update

import io.loadify.core.model.AppError

/**
 * Where the app-update pipeline is. Transitions (anything else is ignored):
 *
 * ```
 * Idle/UpToDate/Failed ─check→ Checking ─→ UpToDate | Available | Failed
 * Available ─update→ NeedsInstallPermission (until allowed) ─→ Downloading ─→ Verifying
 *   ─→ ReadyToInstall ─→ Installing ─→ (app restarts) | ReadyToInstall (cancelled) | Failed
 * Downloading ─cancel→ Available (the partial file is kept and resumed later)
 * ```
 */
sealed interface UpdateState {
    /** The release this state is about, if any. */
    val release: AppRelease? get() = null

    data object Idle : UpdateState

    data object Checking : UpdateState

    /** @property currentVersion the running version, which is the newest published. */
    data class UpToDate(val currentVersion: String) : UpdateState

    data class Available(override val release: AppRelease) : UpdateState

    /** Android needs "Install unknown apps" allowed for Loadify before it can install. */
    data class NeedsInstallPermission(override val release: AppRelease) : UpdateState

    data class Downloading(
        override val release: AppRelease,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateState {
        /** 0..100. */
        val percent: Int get() = if (totalBytes <= 0) 0 else ((downloadedBytes * 100) / totalBytes).toInt()
    }

    data class Verifying(override val release: AppRelease) : UpdateState

    /** Downloaded and verified; waiting to be handed to Android (again, if the person cancelled). */
    data class ReadyToInstall(override val release: AppRelease) : UpdateState

    data class Installing(override val release: AppRelease) : UpdateState

    data class Failed(val error: AppError, override val release: AppRelease?) : UpdateState
}
