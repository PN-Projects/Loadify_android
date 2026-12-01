package io.loadify.core.update.internal

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.outcomeOf
import java.io.File
import java.io.FileInputStream
import kotlinx.coroutines.runInterruptible

/** What Android reported for an install session. */
internal sealed interface InstallStatus {
    /** Android needs the person to confirm; [confirm] must be started from an activity. */
    data class NeedsConfirmation(val confirm: Intent) : InstallStatus

    data object Success : InstallStatus

    /** The person declined or closed the confirmation. */
    data object Aborted : InstallStatus

    /** @property code `PackageInstaller.STATUS_*`. */
    data class Failure(val code: Int, val message: String?) : InstallStatus
}

/** Android's package installer, as the updater uses it. Fakeable for tests. */
internal interface InstallGateway {
    /** Whether Android lets Loadify install apps ("Install unknown apps"). */
    fun canInstall(): Boolean

    /** The settings screen where that is allowed for Loadify. */
    fun permissionSettings(): Intent

    /** Streams [apk] into a new session and commits it; the outcome arrives as [InstallStatus]. */
    suspend fun install(apk: File): Outcome<Unit, AppError>

    /** Abandons Loadify's own sessions left over from an earlier run. */
    fun abandonStaleSessions()
}

/**
 * [InstallGateway] over [PackageInstaller]. Sessions report to [UpdateInstallReceiver] through an
 * explicit, package-scoped PendingIntent; the receiver is not exported.
 */
internal class PackageInstallerGateway(private val context: Context) : InstallGateway {
    private val installer: PackageInstaller get() = context.packageManager.packageInstaller

    override fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    override fun permissionSettings(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null))

    override suspend fun install(apk: File): Outcome<Unit, AppError> = outcomeOf(::errorOf) {
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Lets Android skip the prompt only where policy allows (Loadify is the installer of
                // record); otherwise it still asks, which is the normal sideloaded case.
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                runInterruptible {
                    FileInputStream(apk).use { input ->
                        session.openWrite(SESSION_ENTRY, 0, apk.length()).use { out ->
                            input.copyTo(out, BUFFER_BYTES)
                            session.fsync(out)
                        }
                    }
                }
                session.commit(statusReceiver(id).intentSender)
            }
        } catch (e: Throwable) {
            // Never leave a half-written session behind; the error itself is mapped by outcomeOf.
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }

    override fun abandonStaleSessions() {
        installer.mySessions.filter { it.appPackageName == context.packageName }.forEach { info ->
            runCatching { installer.abandonSession(info.sessionId) }
        }
    }

    private fun statusReceiver(sessionId: Int): PendingIntent {
        val intent = Intent(context, UpdateInstallReceiver::class.java).setPackage(context.packageName)
        // MUTABLE is required: the installer adds the status extras. The intent is explicit
        // (component + package), so nothing else can receive or redirect it.
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(context, sessionId, intent, flags)
    }

    private fun errorOf(e: Throwable): AppError =
        AppError.UpdateInstallFailed(e, e.message?.take(MAX_DETAIL) ?: e.javaClass.simpleName)

    private companion object {
        const val SESSION_ENTRY = "base.apk"
        const val BUFFER_BYTES = 64 * 1024
        const val MAX_DETAIL = 200
    }
}
