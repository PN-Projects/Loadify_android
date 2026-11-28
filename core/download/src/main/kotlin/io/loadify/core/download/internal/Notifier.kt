package io.loadify.core.download.internal

import android.app.Notification
import io.loadify.core.model.AppError
import io.loadify.core.model.download.DownloadJob

/** Aggregate of everything running, for the ongoing notification. */
internal data class OngoingSummary(
    val running: Int,
    val queued: Int,
    val bytesPerSec: Double,
    val downloadedBytes: Long,
    val totalBytes: Long?,
)

/** All user-visible notifications. Must never throw (notifications may be disabled). */
internal interface Notifier {
    fun ongoing(summary: OngoingSummary): Notification

    fun updateOngoing(summary: OngoingSummary)

    fun completed(job: DownloadJob, savedUri: String, displayName: String)

    fun failed(job: DownloadJob, error: AppError)

    /** Android 15+ ended the foreground service: "Downloads paused by Android · Tap to continue". */
    fun pausedBySystem()

    fun clearOngoing()
}
