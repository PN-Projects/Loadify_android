package io.loadify.core.download.internal

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.loadify.core.model.common.AppLogger
import javax.inject.Inject

/**
 * Starts [DownloadService]. Starting is idempotent (an already-running service just receives
 * another onStartCommand). If Android refuses a background start, jobs keep running while the
 * process lives and the reconciler resumes them on the next launch.
 */
internal class AndroidServiceController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val logger: AppLogger,
) : ServiceController {
    override fun ensureRunning() {
        try {
            ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
        } catch (e: IllegalStateException) {
            // Android 12+ throws ForegroundServiceStartNotAllowedException (an IllegalStateException)
            // for background starts; its class name in the log says which case occurred.
            logger.warn(TAG, "download service not started: ${e.javaClass.simpleName}", e)
        }
    }

    private companion object {
        const val TAG = "ServiceController"
    }
}
