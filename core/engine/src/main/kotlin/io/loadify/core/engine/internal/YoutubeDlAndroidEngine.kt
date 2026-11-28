package io.loadify.core.engine.internal

import android.content.Context
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import dagger.hilt.android.qualifiers.ApplicationContext
import io.loadify.core.algo.url.Redactor
import io.loadify.core.engine.DownloadRequest
import io.loadify.core.engine.EngineEvent
import io.loadify.core.engine.ProbeData
import io.loadify.core.engine.ProbeOptions
import io.loadify.core.engine.YtDlpEngine
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.AppDispatchers
import io.loadify.core.model.common.AppLogger
import io.loadify.core.model.download.DownloadStage
import io.loadify.core.model.onErr
import io.loadify.core.model.onOk
import io.loadify.core.model.outcomeOf
import io.loadify.core.model.settings.EngineChannel
import io.loadify.core.model.settings.EngineVersion
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient

/**
 * The single youtubedl-android adapter.
 *
 * Concurrency: blocking library calls run on the bounded `engine` dispatcher inside
 * [runInterruptible], so coroutine cancellation interrupts the waiting thread; the library then
 * destroys the Python process and [ProcessReaper] kills any FFmpeg/aria2c children.
 * [updateGate] makes engine updates exclusive with running processes (replacing the yt-dlp zip
 * under a running Python process would break it).
 */
@Singleton
internal class YoutubeDlAndroidEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: AppDispatchers,
    @EngineUpdateHttp private val updateClient: OkHttpClient,
    private val reaper: ProcessReaper,
    private val logger: AppLogger,
) : YtDlpEngine {
    private val initLock = Mutex()

    @Volatile private var initialized = false
    private val updateGate = Mutex()
    private val running = AtomicInteger(0)
    private val markers = ConcurrentHashMap<String, String>()

    @Volatile private var cachedVersion: String? = null

    private val ytDlp: YoutubeDL get() = YoutubeDL.getInstance()

    private val updater by lazy {
        val dir = File(File(context.noBackupFilesDir, YoutubeDL.baseName), YoutubeDL.ytdlpDirName)
        EngineUpdater(updateClient, File(dir, YoutubeDL.ytdlpBin))
    }

    override suspend fun init(): Outcome<Unit, AppError> {
        if (initialized) return Outcome.Ok(Unit)
        return initLock.withLock {
            if (initialized) return@withLock Outcome.Ok(Unit)
            withContext(dispatchers.io) {
                outcomeOf({ AppError.EngineInitFailed(it, Redactor.redactText(it.message.orEmpty(), DETAIL_MAX)) }) {
                    ytDlp.init(context)
                    FFmpeg.getInstance().init(context)
                    Aria2c.getInstance().init(context)
                    initialized = true
                }
            }.onErr { logger.error(TAG, "engine init failed: ${it.detail}", it.cause) }
        }
    }

    override suspend fun probe(url: String, options: ProbeOptions): Outcome<ProbeData, AppError> {
        val ready = init()
        if (ready is Outcome.Err) return ready
        val processId = "probe-${UUID.randomUUID()}"
        val request = YoutubeDLRequest(url).addCommands(CommandBuilder.probe(options))
        val response = withTimeoutOrNull(options.timeoutSec * MILLIS) {
            outcomeOf(::mapFailure) {
                runEngine(processId, marker = null) { ytDlp.execute(request, processId, false, null) }
            }
        } ?: return Outcome.Err(AppError.TimeoutProbe(detail = "probe exceeded ${options.timeoutSec}s"))
        return when (response) {
            is Outcome.Err -> response.also { logger.warn(TAG, "probe failed: ${it.error.code} ${it.error.detail}") }
            is Outcome.Ok -> withContext(dispatchers.default) { ProbeJsonParser.parse(response.value.out, url) }
        }
    }

    override fun download(request: DownloadRequest): Flow<EngineEvent> = channelFlow {
        val ready = init()
        if (ready is Outcome.Err) {
            send(EngineEvent.Failed(ready.error, logTail = ""))
            return@channelFlow
        }
        val staging = request.stagingDir
        val prepared =
            withContext(dispatchers.io) { outcomeOf(AppErrorMapper::fromThrowable) { prepareStaging(staging) } }
        if (prepared is Outcome.Err) {
            send(EngineEvent.Failed(prepared.error, logTail = ""))
            return@channelFlow
        }

        val aggregator = ProgressAggregator(request.selection.estimatedBytes)
        val tail = LogTail()
        var lastStage: DownloadStage? = null
        // Runs on the library's single stdout-reader thread: aggregator/tail/lastStage are confined to it.
        val onLine: (Float, Long, String) -> Unit = { _, _, line ->
            val event: EngineEvent? = when (val parsed = OutputLineParser.parse(line)) {
                is OutputLine.Download -> aggregator.update(parsed)

                is OutputLine.Stage -> parsed.stage.takeIf { it != lastStage }?.let {
                    lastStage = it
                    EngineEvent.Stage(it)
                }

                null -> null.also { tail.add(line) }
            }
            // Blocks the reader (back-pressure) if the collector lags; fails fast once cancelled.
            if (event != null) trySendBlocking(event)
        }
        val ytRequest = YoutubeDLRequest(request.url).addCommands(CommandBuilder.download(request))
        val result = outcomeOf(::mapFailure) {
            runEngine(request.processId, marker = staging.absolutePath) {
                ytDlp.execute(ytRequest, request.processId, false, onLine)
            }
        }
        val terminal = when (result) {
            is Outcome.Ok -> {
                val files = withContext(dispatchers.io) { FinalOutputs.collect(staging) }
                if (files.isEmpty()) {
                    EngineEvent.Failed(AppError.PostprocessFailed(detail = "no output file"), tail.text())
                } else {
                    EngineEvent.Completed(files)
                }
            }

            is Outcome.Err -> {
                logger.warn(TAG, "download ${request.processId} failed: ${result.error.code} ${result.error.detail}")
                EngineEvent.Failed(result.error, tail.text(extra = result.error.cause?.message))
            }
        }
        send(terminal)
    }

    override suspend fun cancel(processId: String) {
        withContext(dispatchers.io) { kill(processId) }
    }

    override suspend fun update(channel: EngineChannel): Outcome<EngineVersion, AppError> {
        val ready = init()
        if (ready is Outcome.Err) return ready
        return updateGate.withLock {
            if (running.get() > 0) return@withLock Outcome.Err(AppError.EngineBusy())
            val current = queryVersion(gated = false)
            withContext(dispatchers.io) { updater.update(channel, current) { queryVersion(gated = false) } }
                .onOk {
                    cachedVersion = it.current
                    logger.info(TAG, "engine ${it.previous} -> ${it.current} (updated=${it.updated})")
                }
                .onErr { logger.warn(TAG, "engine update failed: ${it.code} ${it.detail}", it.cause) }
        }
    }

    override suspend fun version(): String? {
        cachedVersion?.let { return it }
        if (init() is Outcome.Err) return null
        return queryVersion(gated = true)?.also { cachedVersion = it }
    }

    override fun isBusy(): Boolean = running.get() > 0

    private suspend fun queryVersion(gated: Boolean): String? {
        val processId = "version-${UUID.randomUUID()}"
        val request = YoutubeDLRequest(emptyList<String>()).addOption("--version")
        val result = withTimeoutOrNull(VERSION_TIMEOUT_MS) {
            outcomeOf(::mapFailure) {
                runEngine(processId, marker = null, gated = gated) { ytDlp.execute(request, processId, false, null) }
            }
        }
        return (result as? Outcome.Ok<YoutubeDLResponse>)?.value?.out
            ?.lineSequence()?.firstOrNull()?.trim()
            ?.takeIf { VERSION_PATTERN.matches(it) }
    }

    /**
     * Runs a blocking engine call. [gated] calls wait while an update holds [updateGate]; the
     * update itself runs its own calls ungated (it already owns the gate).
     */
    private suspend fun <T> runEngine(processId: String, marker: String?, gated: Boolean = true, block: () -> T): T {
        if (gated) updateGate.withLock { running.incrementAndGet() } else running.incrementAndGet()
        if (marker != null) markers[processId] = marker
        try {
            return withContext(dispatchers.engine) {
                try {
                    runInterruptible { block() }
                } catch (e: CancellationException) {
                    withContext(NonCancellable) { kill(processId) }
                    throw e
                }
            }
        } finally {
            markers.remove(processId)
            running.decrementAndGet()
        }
    }

    /** Idempotent: destroying an unknown id is a no-op; reaping finds nothing once children exit. */
    private fun kill(processId: String) {
        ytDlp.destroyProcessById(processId)
        markers[processId]?.let { marker ->
            val reaped = reaper.reap(marker)
            if (reaped > 0) logger.info(TAG, "reaped $reaped child process(es) of $processId")
        }
    }

    private fun prepareStaging(staging: File) {
        val tmp = File(staging, CommandBuilder.TEMP_SUBDIR)
        if (!tmp.isDirectory && !tmp.mkdirs()) throw IOException("Cannot create staging directory")
        // A stale path list from an earlier attempt must not be mistaken for this attempt's output.
        File(staging, CommandBuilder.FINAL_PATHS_FILE).delete()
    }

    private fun mapFailure(t: Throwable): AppError = when (t) {
        is YoutubeDLException -> AppErrorMapper.fromEngineText(t.message, t)
        is YoutubeDL.CanceledException -> AppError.Unknown(t, "engine process was stopped")
        else -> AppErrorMapper.fromThrowable(t)
    }

    private companion object {
        const val TAG = "Engine"
        const val MILLIS = 1_000L
        const val VERSION_TIMEOUT_MS = 30_000L
        const val DETAIL_MAX = 300
        val VERSION_PATTERN = Regex("""\d{4}\.\d{2}\.\d{2}(?:\.\d+)?""")
    }
}
