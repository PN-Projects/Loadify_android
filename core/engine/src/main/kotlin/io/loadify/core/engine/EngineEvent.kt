package io.loadify.core.engine

import io.loadify.core.model.AppError
import io.loadify.core.model.download.DownloadStage
import java.io.File

/**
 * Events from one download process. Progress is reported in bytes across all files
 * of the job (video + audio streams are summed), not per stream.
 */
sealed interface EngineEvent {
    /**
     * @property totalBytes best known total for the whole job (exact, estimated or the selection's
     *   estimate), or null when nothing is known.
     * @property engineSpeed yt-dlp's instantaneous speed in bytes/s (smoothed later by A6).
     */
    data class Progress(
        val downloadedBytes: Long,
        val totalBytes: Long?,
        val engineSpeed: Double?,
        val engineEtaSec: Long?,
    ) : EngineEvent

    data class Stage(val stage: DownloadStage) : EngineEvent

    /** Terminal success. [files] lists every output in staging; the primary media file is first. */
    data class Completed(val files: List<File>) : EngineEvent

    /** Terminal failure with a redacted tail of the engine log for the Failure sheet (≤ 40 lines). */
    data class Failed(val error: AppError, val logTail: String) : EngineEvent
}
