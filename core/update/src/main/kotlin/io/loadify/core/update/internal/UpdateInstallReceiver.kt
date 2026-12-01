package io.loadify.core.update.internal

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Hands install-session results from [UpdateInstallReceiver] to the updater. */
@Singleton
internal class InstallStatusBus @Inject constructor() {
    private val events = MutableSharedFlow<InstallStatus>(extraBufferCapacity = BUFFER)
    val statuses: SharedFlow<InstallStatus> = events.asSharedFlow()

    fun post(status: InstallStatus) {
        events.tryEmit(status)
    }

    private companion object {
        const val BUFFER = 8
    }
}

/**
 * Receives install-session results. Not exported: only Loadify's own explicit PendingIntent
 * (given to PackageInstaller) can reach it. Parsing is a pure function so it is testable.
 */
internal class UpdateInstallReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun installStatusBus(): InstallStatusBus
    }

    override fun onReceive(context: Context, intent: Intent) {
        val bus = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java).installStatusBus()
        bus.post(statusOf(intent))
    }

    companion object {
        fun statusOf(intent: Intent): InstallStatus =
            when (val code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> confirmIntent(intent)
                    ?.let { InstallStatus.NeedsConfirmation(it) }
                    ?: InstallStatus.Failure(code, "installer gave no confirmation screen")

                PackageInstaller.STATUS_SUCCESS -> InstallStatus.Success

                PackageInstaller.STATUS_FAILURE_ABORTED -> InstallStatus.Aborted

                else -> InstallStatus.Failure(code, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
            }

        private fun confirmIntent(intent: Intent): Intent? {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            }
            @Suppress("DEPRECATION")
            return intent.getParcelableExtra(Intent.EXTRA_INTENT)
        }
    }
}
