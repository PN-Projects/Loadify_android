package io.loadify.core.engine.internal

import io.loadify.core.model.download.DownloadStage

/** One meaningful line of yt-dlp stdout, as recognised by [OutputLineParser]. */
internal sealed interface OutputLine {
    /**
     * A `--progress-template download:` line. Numeric fields are null when yt-dlp printed `NA`.
     *
     * @property formatId the stream being downloaded (video and audio are separate files).
     */
    data class Download(
        val status: String,
        val downloadedBytes: Long?,
        val totalBytes: Long?,
        val totalBytesEstimate: Long?,
        val speed: Double?,
        val etaSec: Long?,
        val formatId: String,
    ) : OutputLine {
        val isFinished: Boolean get() = status == "finished"
    }

    /** A post-processing stage change (merge, convert, embed). */
    data class Stage(val stage: DownloadStage) : OutputLine
}
