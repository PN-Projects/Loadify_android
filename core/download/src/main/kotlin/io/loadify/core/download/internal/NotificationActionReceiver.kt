package io.loadify.core.download.internal

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import io.loadify.core.data.di.ApplicationScope
import io.loadify.core.download.DownloadManager
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Handles "Pause all" from the ongoing notification. Not exported. */
@AndroidEntryPoint
internal class NotificationActionReceiver : BroadcastReceiver() {
    @Inject lateinit var manager: DownloadManager

    @Inject @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_PAUSE_ALL) return
        val pending = goAsync()
        scope.launch {
            try {
                manager.pauseAll()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_PAUSE_ALL = "io.loadify.action.PAUSE_ALL"
    }
}
