package io.loadify.core.model.download

/**
 * Live, high-frequency progress for one job, held in memory only.
 *
 * @property percent 0..100, or null when the total is unknown (indeterminate bar).
 * @property speedBytesPerSec EMA-smoothed speed, null until the first sample.
 * @property etaSec windowed ETA, null when hidden (speed < 1 KB/s or total unknown).
 */
data class Progress(
    val downloadedBytes: Long,
    val totalBytes: Long?,
    val percent: Float?,
    val speedBytesPerSec: Double?,
    val etaSec: Long?,
    val stage: DownloadStage,
) {
    companion object {
        val Initial: Progress = Progress(
            downloadedBytes = 0,
            totalBytes = null,
            percent = null,
            speedBytesPerSec = null,
            etaSec = null,
            stage = DownloadStage.DOWNLOADING,
        )
    }
}
