package io.loadify.core.engine

import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.settings.EngineChannel
import io.loadify.core.model.settings.EngineVersion
import kotlinx.coroutines.flow.Flow

/**
 * The only abstraction over yt-dlp. Everything that knows yt-dlp's command line,
 * output format or failure messages lives behind this interface; callers deal in domain types.
 *
 * Expected failures are returned as [Outcome.Err] / [EngineEvent.Failed], never thrown.
 * Cancellation (coroutine cancellation of the caller) always kills the underlying process and
 * every child process it started.
 */
interface YtDlpEngine {
    /** Extracts the embedded Python/FFmpeg on first use. Idempotent; concurrent callers share one init. */
    suspend fun init(): Outcome<Unit, AppError>

    /** One metadata extraction for an already-normalised [url]. Bounded by [ProbeOptions.timeoutSec]. */
    suspend fun probe(url: String, options: ProbeOptions): Outcome<ProbeData, AppError>

    /**
     * Cold flow: collecting starts the yt-dlp process, cancelling the collector kills it.
     * Emits [EngineEvent.Progress]/[EngineEvent.Stage] and ends with exactly one of
     * [EngineEvent.Completed] or [EngineEvent.Failed].
     */
    fun download(request: DownloadRequest): Flow<EngineEvent>

    /** Kills the process registered under [processId] (and its children). Idempotent. */
    suspend fun cancel(processId: String)

    /**
     * Downloads, verifies (SHA-256) and self-tests a new yt-dlp, keeping the previous one until
     * the new one passes. Refuses with [AppError.EngineBusy] while any engine process runs.
     */
    suspend fun update(channel: EngineChannel): Outcome<EngineVersion, AppError>

    /** Installed yt-dlp version, or null if the engine cannot start. */
    suspend fun version(): String?

    /** True while any yt-dlp process is running (used to gate automatic updates). */
    fun isBusy(): Boolean
}
