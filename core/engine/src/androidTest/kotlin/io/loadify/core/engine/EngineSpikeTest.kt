package io.loadify.core.engine

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.loadify.core.algo.url.WebUrl
import io.loadify.core.engine.internal.EngineModule
import io.loadify.core.engine.internal.ProcessReaper
import io.loadify.core.engine.internal.YoutubeDlAndroidEngine
import io.loadify.core.engine.resolve.EngineUpdatePolicy
import io.loadify.core.engine.resolve.LinkResolver
import io.loadify.core.engine.resolve.OkHttpLinkHttp
import io.loadify.core.engine.resolve.RetryProfiles
import io.loadify.core.model.ErrorCode
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.AppDispatchers
import io.loadify.core.model.common.AppLogger
import io.loadify.core.model.media.FormatSelection
import io.loadify.core.model.media.MediaKind
import io.loadify.core.model.media.ProbeResult
import io.loadify.core.model.settings.EngineChannel
import io.loadify.core.model.settings.FilenameTemplate
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.BeforeClass
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * The real engine against real sites on a device.
 * Results are printed under the `LiveSmoke` log tag.
 */
@LiveSmoke
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class EngineSpikeTest {

    companion object {
        private const val TAG = "LiveSmoke"
        private lateinit var engine: YoutubeDlAndroidEngine
        private lateinit var resolver: LinkResolver
        private lateinit var stagingRoot: File

        private val logger = object : AppLogger {
            override fun debug(tag: String, message: String) = Unit.also { Log.d(tag, message) }
            override fun info(tag: String, message: String) = Unit.also { Log.i(tag, message) }
            override fun warn(
                tag: String,
                message: String,
                error: Throwable?,
            ) = Unit.also { Log.w(tag, message, error) }
            override fun error(
                tag: String,
                message: String,
                error: Throwable?,
            ) = Unit.also { Log.e(tag, message, error) }
        }

        @BeforeClass
        @JvmStatic
        fun setUp() {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val dispatchers =
                AppDispatchers(
                    Dispatchers.Main,
                    Dispatchers.Default,
                    Dispatchers.IO,
                    Dispatchers.IO.limitedParallelism(4),
                )
            val resolverClient = EngineModule.resolverClient()
            engine =
                YoutubeDlAndroidEngine(
                    context,
                    dispatchers,
                    EngineModule.updateClient(resolverClient),
                    ProcessReaper(),
                    logger,
                )
            val profiles = (
                RetryProfiles.parse(
                    context.assets.open("retry_profiles.json").bufferedReader().readText(),
                ) as Outcome.Ok
                ).value
            val noUpdates = object : EngineUpdatePolicy {
                override suspend fun mayAutoUpdate() = false
                override suspend fun recordAutoUpdateAttempt() = Unit
                override suspend fun channel() = EngineChannel.STABLE
            }
            resolver = LinkResolver(engine, OkHttpLinkHttp(resolverClient), { profiles }, noUpdates)
            stagingRoot = File(context.filesDir, "spike-staging").apply {
                deleteRecursively()
                mkdirs()
            }
        }

        private fun report(name: String, outcome: String) = Log.i(TAG, "RESULT | $name | $outcome")
    }

    private suspend fun resolve(name: String, url: String): Outcome<ProbeResult, *> {
        val started = System.nanoTime()
        val steps = mutableListOf<String>()
        val result = resolver.resolve(requireNotNull(WebUrl.parse(url))) { steps += it.toString() }
        val ms = (System.nanoTime() - started) / 1_000_000
        val summary = when (result) {
            is Outcome.Ok -> when (val r = result.value) {
                is ProbeResult.Single ->
                    "OK single '${r.info.title.take(40)}' formats=${r.info.formats.size} via=${r.resolvedVia} ${ms}ms"

                is ProbeResult.Playlist -> "OK playlist '${r.info.title.take(
                    40,
                )}' entries=${r.info.entries.size} ${ms}ms"
            }

            is Outcome.Err -> "ERR ${result.error.code} '${result.error.detail?.take(160)}' steps=$steps ${ms}ms"
        }
        report(name, summary)
        return result
    }

    @Test
    fun a_initAndVersion() = runBlocking<Unit> {
        val init = engine.init()
        report("init", init.toString())
        init shouldBe Outcome.Ok(Unit)
        val version = engine.version()
        report("version", version.toString())
        version shouldNotBe null
    }

    @Test
    fun b_probeYoutube() = runBlocking<Unit> {
        val r = resolve("youtube watch", "https://www.youtube.com/watch?v=jNQXAC9IVRw")
        (r is Outcome.Ok) shouldBe true
    }

    @Test
    fun c_probeYoutubeShortsAndShortLink() = runBlocking<Unit> {
        resolve("youtu.be short link", "https://youtu.be/jNQXAC9IVRw")
        resolve("youtube shorts path", "https://www.youtube.com/shorts/jNQXAC9IVRw")
    }

    @Test
    fun d_probeInstagramVimeoDirect() = runBlocking<Unit> {
        // Instagram often requires login without cookies: either a result or a specific error is acceptable.
        val ig = resolve("instagram reel", "https://www.instagram.com/reel/C5bRXwFrJxN/")
        if (ig is Outcome.Err) (ig.error.code != ErrorCode.UNKNOWN) shouldBe true
        resolve("vimeo", "https://vimeo.com/76979871")
        val direct = resolve("direct mp4", "https://www.w3schools.com/html/mov_bbb.mp4")
        (direct is Outcome.Ok) shouldBe true
    }

    @Test
    fun e_downloadSmallAudio() = runBlocking<Unit> {
        val last = downloadAll(
            "download audio",
            DownloadRequest(
                "spike-audio",
                "https://www.youtube.com/watch?v=jNQXAC9IVRw",
                FormatSelection(kind = MediaKind.AUDIO, qualityLabel = "M4A"),
                File(stagingRoot, "audio"),
                FilenameTemplate.TITLE,
            ),
        )
        (last is EngineEvent.Completed) shouldBe true
    }

    @Test
    fun f_cancelMidDownloadLeavesNoProcesses() = runBlocking<Unit> {
        val staging = File(stagingRoot, "cancel").apply { mkdirs() }
        val selection = FormatSelection(kind = MediaKind.VIDEO, qualityLabel = "1080p", presetMaxHeight = 1080)
        val request = DownloadRequest(
            processId = "spike-cancel",
            url = "https://www.youtube.com/watch?v=aqz-KE-bpKQ",
            selection = selection,
            stagingDir = staging,
            filenameTemplate = FilenameTemplate.TITLE,
        )
        val firstProgress = CompletableDeferred<Long>()
        val job = launch(Dispatchers.Default) {
            engine.download(request).collect { event ->
                if (event is EngineEvent.Progress &&
                    event.downloadedBytes > 0
                ) {
                    firstProgress.complete(event.downloadedBytes)
                }
            }
        }
        val bytes = withTimeout(120_000) { firstProgress.await() }
        job.cancelAndJoin()
        // Children receive SIGKILL synchronously, but give the kernel a moment to reap them.
        var survivors = Int.MAX_VALUE
        repeat(20) {
            survivors = ProcessReaper().reap(staging.absolutePath) { }
            if (survivors == 0) return@repeat
            delay(100)
        }
        report("cancel after $bytes bytes", "survivors=$survivors")
        report(
            "cancel",
            "busy=${engine.isBusy()} survivors=$survivors partials=${staging.walk().count {
                it.name.endsWith(".part")
            }}",
        )
        engine.isBusy() shouldBe false
        survivors shouldBe 0
    }

    private fun video(maxHeight: Int) =
        FormatSelection(kind = MediaKind.VIDEO, qualityLabel = "${maxHeight}p", presetMaxHeight = maxHeight)

    /**
     * Mirrors the JobRunner retry policy: POSTPROCESS_FAILED retries once without
     * embedding; FORBIDDEN retries once (fresh extraction). Reports whether a retry was needed.
     */
    private suspend fun downloadAll(name: String, request: DownloadRequest): EngineEvent {
        var attempt = request
        repeat(3) { n ->
            val events = withTimeout(240_000) { engine.download(attempt).toList() }
            val last = events.last()
            val stages = events.filterIsInstance<EngineEvent.Stage>().map { it.stage }
            val maxBytes = events.filterIsInstance<EngineEvent.Progress>().maxOfOrNull { it.downloadedBytes }
            val files = (last as? EngineEvent.Completed)?.files?.joinToString { "${it.name}(${it.length()})" }
            val code = (last as? EngineEvent.Failed)?.error?.code
            report(
                name,
                "attempt=${n + 1} ${last::class.simpleName} $code stages=$stages maxBytes=$maxBytes files=$files",
            )
            if (last is EngineEvent.Failed) {
                last.logTail.lines().filter { it.startsWith("ERROR") }.forEach { report("$name log", it.take(300)) }
            }
            attempt = when (code) {
                ErrorCode.POSTPROCESS_FAILED -> attempt.copy(
                    processId = attempt.processId + "-r",
                    simplifiedPostprocessing = true,
                )

                ErrorCode.FORBIDDEN -> attempt.copy(processId = attempt.processId + "-f")

                else -> return last
            }
        }
        return engine.download(attempt).toList().last()
    }

    @Test
    fun h_probesAfterUpdate() = runBlocking<Unit> {
        resolve("vimeo after update", "https://vimeo.com/76979871")
        resolve("instagram after update", "https://www.instagram.com/reel/C5bRXwFrJxN/")
        resolve("youtube after update", "https://www.youtube.com/watch?v=jNQXAC9IVRw")
    }

    @Test
    fun i_videoMergeMp4() = runBlocking<Unit> {
        val last = downloadAll(
            "download video 240p",
            DownloadRequest(
                "spike-video",
                "https://www.youtube.com/watch?v=jNQXAC9IVRw",
                video(240),
                File(stagingRoot, "video"),
                FilenameTemplate.TITLE,
            ),
        )
        (last is EngineEvent.Completed) shouldBe true
    }

    @Test
    fun j_turboAria2c() = runBlocking<Unit> {
        val last = downloadAll(
            "download turbo",
            DownloadRequest(
                "spike-turbo",
                "https://www.youtube.com/watch?v=jNQXAC9IVRw",
                video(240),
                File(stagingRoot, "turbo"),
                FilenameTemplate.TITLE,
                turbo = true,
            ),
        )
        (last is EngineEvent.Completed) shouldBe true
    }

    @Test
    fun k_pauseThenResumeContinuesFromPartFile() = runBlocking<Unit> {
        val staging = File(stagingRoot, "resume")
        val base = DownloadRequest(
            "spike-resume-1",
            "https://www.youtube.com/watch?v=aqz-KE-bpKQ",
            video(360),
            staging,
            FilenameTemplate.TITLE,
        )
        suspend fun runUntil(request: DownloadRequest, minBytes: Long): Long {
            val reached = CompletableDeferred<Long>()
            val job = launch(Dispatchers.Default) {
                engine.download(request).collect { e ->
                    if (e is EngineEvent.Progress && e.downloadedBytes >= minBytes) reached.complete(e.downloadedBytes)
                    // Fail fast with the engine's own reason instead of waiting for the timeout.
                    if (e is EngineEvent.Failed) {
                        reached.completeExceptionally(
                            AssertionError("engine failed: ${e.error.code} ${e.logTail.takeLast(3)}"),
                        )
                    }
                }
                reached.completeExceptionally(AssertionError("download ended before $minBytes bytes"))
            }
            val bytes = withTimeout(180_000) { reached.await() }
            job.cancelAndJoin()
            return bytes
        }
        val paused = runUntil(base, minBytes = 3_000_000)
        val partBytes = staging.walk().filter { it.name.endsWith(".part") }.sumOf { it.length() }
        val firstAfterResume = runUntil(base.copy(processId = "spike-resume-2"), minBytes = 1)
        report("resume", "paused=$paused partOnDisk=$partBytes firstReportAfterResume=$firstAfterResume")
        (firstAfterResume >= partBytes / 2) shouldBe true
    }

    @Test
    fun g_updateEngine() = runBlocking<Unit> {
        val result = engine.update(EngineChannel.STABLE)
        report("update", result.toString())
        val version = engine.version()
        report("version after update", version.toString())
        version shouldNotBe null
    }
}
