package io.loadify.core.download.internal

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import io.loadify.core.algo.progress.Formatters
import io.loadify.core.download.DownloadIntents
import io.loadify.core.download.R
import io.loadify.core.model.AppError
import io.loadify.core.model.common.AppLogger
import io.loadify.core.model.download.DownloadJob
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Notifications: one low-importance ongoing notification for the service,
 * completion and failure on their own channels. Posting silently does nothing when the user
 * denied notifications; downloads never depend on it.
 */
@Singleton
internal class AndroidNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val logger: AppLogger,
) : Notifier {
    private val manager = NotificationManagerCompat.from(context)

    init {
        manager.createNotificationChannelsCompat(
            listOf(
                channel(CHANNEL_ONGOING, R.string.channel_ongoing, NotificationManagerCompat.IMPORTANCE_LOW),
                channel(CHANNEL_DONE, R.string.channel_done, NotificationManagerCompat.IMPORTANCE_DEFAULT),
                channel(CHANNEL_FAILED, R.string.channel_failed, NotificationManagerCompat.IMPORTANCE_DEFAULT),
            ),
        )
    }

    private fun channel(id: String, name: Int, importance: Int): NotificationChannelCompat =
        NotificationChannelCompat.Builder(id, importance).setName(context.getString(name)).build()

    override fun ongoing(summary: OngoingSummary): Notification {
        val percent = summary.totalBytes?.takeIf { it > 0 }?.let { (summary.downloadedBytes * PERCENT / it).toInt() }
        val text = buildString {
            append(context.resources.getQuantityString(R.plurals.ongoing_running, summary.running, summary.running))
            if (summary.bytesPerSec > 0) append(" · ").append(Formatters.speed(summary.bytesPerSec))
            if (summary.queued >
                0
            ) {
                append(
                    " · ",
                ).append(
                    context.resources.getQuantityString(R.plurals.ongoing_waiting, summary.queued, summary.queued),
                )
            }
        }
        return NotificationCompat.Builder(context, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_loadify)
            .setContentTitle(context.getString(R.string.ongoing_title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(PERCENT, percent ?: 0, percent == null)
            .setContentIntent(openApp(REQUEST_OPEN, null))
            .addAction(0, context.getString(R.string.action_pause_all), pauseAllIntent())
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    override fun updateOngoing(summary: OngoingSummary) = post(ONGOING_ID, ongoing(summary))

    override fun completed(job: DownloadJob, savedUri: String, displayName: String) {
        val uri = shareable(savedUri)
        val view = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, context.contentResolver.getType(uri))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val open = PendingIntent.getActivity(
            context,
            job.id.value.toInt(),
            Intent.createChooser(view, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_stat_loadify)
            .setContentTitle(context.getString(R.string.done_title))
            .setContentText(displayName)
            .setAutoCancel(true)
            .setContentIntent(open)
            .setGroup(GROUP_DONE)
            .build()
        post(job.id.value.toInt(), notification)
    }

    override fun failed(job: DownloadJob, error: AppError) {
        val notification = NotificationCompat.Builder(context, CHANNEL_FAILED)
            .setSmallIcon(R.drawable.ic_stat_loadify)
            .setContentTitle(context.getString(R.string.failed_title, job.title))
            .setContentText(error.message)
            .setAutoCancel(true)
            .setContentIntent(openApp(job.id.value.toInt(), job.id.value))
            .build()
        post(job.id.value.toInt(), notification)
    }

    override fun pausedBySystem() {
        val notification = NotificationCompat.Builder(context, CHANNEL_FAILED)
            .setSmallIcon(R.drawable.ic_stat_loadify)
            .setContentTitle(context.getString(R.string.system_paused_title))
            .setContentText(context.getString(R.string.system_paused_text))
            .setAutoCancel(true)
            .setContentIntent(openApp(REQUEST_SYSTEM_PAUSED, null))
            .build()
        post(SYSTEM_PAUSED_ID, notification)
    }

    override fun clearOngoing() = manager.cancel(ONGOING_ID)

    /**
     * Legacy saves (Android 8–9) are `file://` paths, which may not be handed to other apps; they
     * go through the app's FileProvider (same authority as `MediaIntents`).
     */
    private fun shareable(savedUri: String): Uri {
        val parsed = savedUri.toUri()
        val path = parsed.path
        return if (parsed.scheme == "file" && path != null) {
            FileProvider.getUriForFile(context, "${context.packageName}.files", File(path))
        } else {
            parsed
        }
    }

    /** Opens the app (its launcher activity); [failedJobId] asks it to show the Failure sheet. */
    private fun openApp(requestCode: Int, failedJobId: Long?): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        launch.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (failedJobId != null) launch.putExtra(DownloadIntents.EXTRA_FAILED_JOB, failedJobId)
        return PendingIntent.getActivity(
            context,
            requestCode,
            launch,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun pauseAllIntent(): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_PAUSE_ALL,
        Intent(context, NotificationActionReceiver::class.java).setAction(NotificationActionReceiver.ACTION_PAUSE_ALL),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun post(id: Int, notification: Notification) {
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!allowed) return
        try {
            manager.notify(id, notification)
        } catch (e: SecurityException) {
            // Permission revoked between the check and the post: downloads continue regardless.
            logger.warn(TAG, "notification not posted", e)
        }
    }

    companion object {
        const val ONGOING_ID = 1
        private const val SYSTEM_PAUSED_ID = 2
        private const val CHANNEL_ONGOING = "downloads_ongoing"
        private const val CHANNEL_DONE = "downloads_done"
        private const val CHANNEL_FAILED = "downloads_failed"
        private const val GROUP_DONE = "io.loadify.DONE"
        private const val REQUEST_OPEN = -1
        private const val REQUEST_PAUSE_ALL = -2
        private const val REQUEST_SYSTEM_PAUSED = -3
        private const val PERCENT = 100
        private const val TAG = "Notifier"
    }
}
