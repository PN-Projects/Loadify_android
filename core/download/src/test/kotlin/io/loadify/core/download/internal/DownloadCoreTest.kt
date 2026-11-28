package io.loadify.core.download.internal

import android.app.Notification
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.loadify.core.download.DownloadStartup
import io.loadify.core.download.EngineRepository
import io.loadify.core.download.NetworkState
import io.loadify.core.engine.DownloadRequest
import io.loadify.core.engine.EngineEvent
import io.loadify.core.model.AppError
import io.loadify.core.model.ErrorCode
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.AppLogger
import io.loadify.core.model.download.DownloadJob
import io.loadify.core.model.download.DownloadStage
import io.loadify.core.model.download.JobId
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.getOrNull
import io.loadify.core.model.media.FormatSelection
import io.loadify.core.model.media.MediaInfo
import io.loadify.core.model.media.MediaKind
import io.loadify.core.model.media.ProbeResult
import io.loadify.core.model.media.RawFormat
import io.loadify.core.model.settings.EngineVersion
import io.loadify.core.model.settings.Settings
import io.loadify.core.testing.FakeClock
import io.loadify.core.testing.FakeEngine
import io.loadify.core.testing.FakeJobRepository
import io.loadify.core.testing.FakeNetworkMonitor
import io.loadify.core.testing.FakeSettingsRepository
import io.loadify.core.testing.FakeStorageLocations
import io.loadify.core.testing.FakeStorageWriter
import io.loadify.core.testing.testAppDispatchers
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The download core with FakeEngine: enqueue → complete, pause/resume, cancel cleanup,
 * process-death reconcile, Wi-Fi-only parking, caps, and the typed retry policy.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadCoreTest {
    @get:Rule
    val temp = TemporaryFolder()

    private class RecordingNotifier : Notifier {
        val completed = CopyOnWriteArrayList<Long>()
        val failed = CopyOnWriteArrayList<ErrorCode>()
        override fun ongoing(summary: OngoingSummary): Notification = error("not used on the JVM")
        override fun updateOngoing(summary: OngoingSummary) = Unit
        override fun completed(job: DownloadJob, savedUri: String, displayName: String) {
            completed += job.id.value
        }
        override fun failed(job: DownloadJob, error: AppError) {
            failed += error.code
        }
        override fun pausedBySystem() = Unit
        override fun clearOngoing() = Unit
    }

    private val silent = object : AppLogger {
        override fun debug(tag: String, message: String) = Unit
        override fun info(tag: String, message: String) = Unit
        override fun warn(tag: String, message: String, error: Throwable?) = Unit
        override fun error(tag: String, message: String, error: Throwable?) = Unit
    }

    /** Wires the real coordinator, runner and manager over fakes for one test. */
    private inner class Harness(scope: TestScope, settings: Settings = Settings(wifiOnly = false)) {
        val clock = FakeClock()
        val engine = FakeEngine()
        val jobs = FakeJobRepository(clock)
        val settingsRepo = FakeSettingsRepository(settings)
        val network = FakeNetworkMonitor()
        val storage = FakeStorageWriter(temp.newFolder())
        val notifier = RecordingNotifier()
        val bus = ProgressBus()
        var serviceStarts = 0
        val locations = FakeStorageLocations(settingsRepo)
        private val dispatchers = testAppDispatchers(StandardTestDispatcher(scope.testScheduler))
        val runner = JobRunner(engine, storage, jobs, settingsRepo, bus, notifier, network, clock, Random(7), silent)
        val coordinator =
            DownloadCoordinator(jobs, settingsRepo, network, runner, {
                serviceStarts++
            }, locations, scope.backgroundScope, dispatchers, silent)
        val manager = DownloadManagerImpl(jobs, locations, coordinator, storage, bus, clock)

        /** A staged output like yt-dlp would leave, so finalize has a real file to copy. */
        fun output(request: DownloadRequest, name: String = "Clip.mp4", bytes: Int = 4_000): File =
            File(request.stagingDir, name).apply { writeBytes(ByteArray(bytes)) }

        fun completes(request: DownloadRequest): Flow<EngineEvent> = flow {
            emit(EngineEvent.Progress(1_000, 4_000, 1e6, 3))
            emit(EngineEvent.Stage(DownloadStage.MERGING))
            emit(EngineEvent.Completed(listOf(output(request))))
        }

        suspend fun enqueue(i: Int = 1, host: String = "youtube.com"): JobId {
            val info = MediaInfo(
                id = "v$i", title = "Video $i", uploader = "u", durationSec = 10, thumbnailUrl = null, isLive = false,
                formats = listOf(RawFormat("18", "mp4")), subtitles = emptyMap(), automaticCaptions = emptyMap(),
                extractor = "Youtube", webpageUrl = "https://$host/$i",
            )
            val probe = ProbeResult.Single(info, "https://$host/watch?v=$i", "https://$host/watch?v=$i", "default")
            val selection =
                FormatSelection(
                    MediaKind.VIDEO,
                    "1080p",
                    videoFormatId = "137",
                    audioFormatId = "140",
                    estimatedBytes = 4_000,
                )
            return requireNotNull(manager.enqueue(probe, selection).getOrNull())
        }

        suspend fun status(id: JobId) = jobs.get(id)?.status
    }

    @Test
    fun `enqueue runs to COMPLETED, saves the file and deletes staging`() = runTest {
        val h = Harness(this)
        h.coordinator.start()
        h.engine.downloadHandler = h::completes
        val id = h.enqueue()
        advanceUntilIdle()
        val job = requireNotNull(h.jobs.get(id))
        job.status shouldBe JobStatus.COMPLETED
        job.finalName shouldBe "Clip.mp4"
        h.storage.saved.single().sizeBytes shouldBe 4_000
        h.storage.stagingUuids() shouldBe emptySet()
        h.notifier.completed shouldContainExactly listOf(id.value)
        h.bus.all.value shouldBe emptyMap()
        (h.serviceStarts > 0) shouldBe true
    }

    @Test
    fun `global and per-host caps are never exceeded`() = runTest {
        val h = Harness(this, Settings(wifiOnly = false, maxParallel = 4))
        h.coordinator.start()
        val gate = CompletableDeferred<Unit>()
        var peak = 0
        h.engine.downloadHandler = { request ->
            flow {
                emit(EngineEvent.Progress(1, 10, null, null))
                peak = maxOf(peak, h.coordinator.state.value.running.size)
                gate.await()
                emit(EngineEvent.Completed(listOf(h.output(request))))
            }
        }
        val ids = (1..5).map { h.enqueue(it, host = "youtube.com") } + (6..7).map { h.enqueue(it, host = "vimeo.com") }
        advanceUntilIdle()
        // Per-host cap 2: two YouTube + two Vimeo may run, never more than four overall.
        h.coordinator.state.value.running.size shouldBe 4
        peak shouldBeLessThanOrEqual 4
        gate.complete(Unit)
        advanceUntilIdle()
        ids.all { h.status(it) == JobStatus.COMPLETED } shouldBe true
    }

    @Test
    fun `pause keeps staging and resume completes the download`() = runTest {
        val h = Harness(this)
        h.coordinator.start()
        var calls = 0
        h.engine.downloadHandler = { request ->
            calls++
            if (calls == 1) {
                flow {
                    h.output(request, "Clip.mp4.part", 1_000)
                    emit(EngineEvent.Progress(1_000, 4_000, null, null))
                    awaitCancellation()
                }
            } else {
                h.completes(request)
            }
        }
        val id = h.enqueue()
        advanceUntilIdle()
        h.status(id) shouldBe JobStatus.RUNNING
        h.manager.pause(id)
        advanceUntilIdle()
        h.status(id) shouldBe JobStatus.PAUSED
        h.storage.stagingUuids().size shouldBe 1
        h.manager.resume(id)
        advanceUntilIdle()
        h.status(id) shouldBe JobStatus.COMPLETED
        calls shouldBe 2
    }

    @Test
    fun `cancel stops the engine and deletes partial data, queued or running`() = runTest {
        val h = Harness(this, Settings(wifiOnly = false, maxParallel = 1))
        h.coordinator.start()
        h.engine.downloadHandler = { request ->
            flow {
                h.output(request, "a.part", 10)
                emit(EngineEvent.Progress(10, 100, null, null))
                awaitCancellation()
            }
        }
        val running = h.enqueue(1)
        val queued = h.enqueue(2, host = "youtube.com")
        advanceUntilIdle()
        h.status(queued) shouldBe JobStatus.QUEUED
        h.manager.cancel(queued)
        h.manager.cancel(running)
        advanceUntilIdle()
        h.status(running) shouldBe JobStatus.CANCELED
        h.status(queued) shouldBe JobStatus.CANCELED
        h.storage.stagingUuids() shouldBe emptySet()
        h.coordinator.state.value.idle shouldBe true
    }

    @Test
    fun `wifi-only parks on metered networks and resumes when unmetered returns`() = runTest {
        val h = Harness(this, Settings(wifiOnly = true))
        h.network.current.value = NetworkState(connected = true, unmetered = false)
        h.coordinator.start()
        var calls = 0
        h.engine.downloadHandler = { request ->
            calls++
            if (calls == 1) {
                flow {
                    emit(EngineEvent.Progress(10, 100, null, null))
                    awaitCancellation()
                }
            } else {
                h.completes(request)
            }
        }
        val id = h.enqueue()
        advanceUntilIdle()
        h.status(id) shouldBe JobStatus.QUEUED
        calls shouldBe 0
        h.network.current.value = NetworkState(connected = true, unmetered = true)
        advanceUntilIdle()
        h.status(id) shouldBe JobStatus.RUNNING
        h.network.current.value = NetworkState(connected = true, unmetered = false)
        advanceUntilIdle()
        h.status(id) shouldBe JobStatus.INTERRUPTED
        h.network.current.value = NetworkState(connected = true, unmetered = true)
        advanceUntilIdle()
        h.status(id) shouldBe JobStatus.COMPLETED
    }

    @Test
    fun `postprocess failure retries once without embedding, then succeeds`() = runTest {
        val h = Harness(this)
        h.coordinator.start()
        h.engine.downloadHandler = { request ->
            if (!request.simplifiedPostprocessing) {
                flow { emit(EngineEvent.Failed(AppError.PostprocessFailed(detail = "webp"), "log")) }
            } else {
                h.completes(request)
            }
        }
        val id = h.enqueue()
        advanceUntilIdle()
        h.status(id) shouldBe JobStatus.COMPLETED
        h.engine.downloadCalls.map { it.simplifiedPostprocessing } shouldBe listOf(false, true)
    }

    @Test
    fun `forbidden retries twice then fails with the error and log`() = runTest {
        val h = Harness(this)
        h.coordinator.start()
        h.engine.downloadHandler = { flow { emit(EngineEvent.Failed(AppError.Forbidden(detail = "403"), "tail")) } }
        val id = h.enqueue()
        advanceUntilIdle()
        val job = requireNotNull(h.jobs.get(id))
        job.status shouldBe JobStatus.FAILED
        job.error.shouldBeInstanceOf<AppError.Forbidden>()
        job.errorLog shouldBe "tail"
        h.engine.downloadCalls.size shouldBe 3
        h.notifier.failed shouldBe listOf(ErrorCode.FORBIDDEN)
        h.manager.retry(id)
        advanceUntilIdle()
        h.engine.downloadCalls.size shouldBe 6
    }

    @Test
    fun `non-retryable errors fail at once and format fallback switches selector`() = runTest {
        val h = Harness(this)
        h.coordinator.start()
        h.engine.downloadHandler = { request ->
            when {
                request.url.contains("v=1") -> flow { emit(EngineEvent.Failed(AppError.LoginRequired(), "")) }
                !request.formatFallback -> flow { emit(EngineEvent.Failed(AppError.FormatUnavailable(), "")) }
                else -> h.completes(request)
            }
        }
        val login = h.enqueue(1)
        val format = h.enqueue(2)
        advanceUntilIdle()
        h.status(login) shouldBe JobStatus.FAILED
        h.status(format) shouldBe JobStatus.COMPLETED
        h.engine.downloadCalls.count { it.url.contains("v=1") } shouldBe 1
    }

    @Test
    fun `free-space pre-check fails before the engine runs`() = runTest {
        val h = Harness(this)
        h.storage.freeStaging = 1_000
        h.coordinator.start()
        val id = h.enqueue()
        advanceUntilIdle()
        val job = requireNotNull(h.jobs.get(id))
        job.status shouldBe JobStatus.FAILED
        job.error?.code shouldBe ErrorCode.NO_SPACE
        h.engine.downloadCalls shouldBe emptyList()
    }

    @Test
    fun `destination lost at finalize pauses with the staged file kept, new location completes`() = runTest {
        val h = Harness(this)
        h.coordinator.start()
        h.engine.downloadHandler = h::completes
        h.storage.saveError = AppError.DestInvalid(detail = "revoked")
        val id = h.enqueue()
        advanceUntilIdle()
        h.status(id) shouldBe JobStatus.PAUSED
        h.jobs.get(id)?.error?.code shouldBe ErrorCode.DEST_INVALID
        h.storage.stagingUuids().size shouldBe 1
        h.storage.saveError = null
        h.manager.changeDestination(id, io.loadify.core.model.download.Destination.SafTree("content://tree/new"))
        advanceUntilIdle()
        h.status(id) shouldBe JobStatus.COMPLETED
    }

    @Test
    fun `offline failure interrupts instead of failing`() = runTest {
        val h = Harness(this)
        h.coordinator.start()
        h.engine.downloadHandler = {
            flow {
                h.network.current.value = NetworkState(connected = false, unmetered = false)
                emit(EngineEvent.Failed(AppError.NoNetwork(), ""))
            }
        }
        val id = h.enqueue()
        advanceUntilIdle()
        h.status(id) shouldBe JobStatus.INTERRUPTED
    }

    @Test
    fun `process death reconciles in-flight jobs, cleans orphans and auto-resumes`() = runTest {
        val h = Harness(this)
        val id = h.enqueue()
        h.jobs.force(id) { it.copy(status = JobStatus.RUNNING) }
        h.storage.stagingDir("orphan-dir")
        h.storage.stagingDir(requireNotNull(h.jobs.get(id)).uuid)
        h.engine.downloadHandler = h::completes
        val engineRepo = object : EngineRepository {
            override suspend fun version() = "x"
            override suspend fun update(): Outcome<EngineVersion, AppError> = Outcome.Err(AppError.EngineBusy())
            override suspend fun autoCheckIfDue() = Unit
        }
        val startup =
            DownloadStartup(
                h.jobs, h.settingsRepo, h.storage, h.coordinator, h.manager, engineRepo, h.locations, backgroundScope,
                testAppDispatchers(
                    StandardTestDispatcher(testScheduler),
                ),
                silent,
            )
        startup.reconcile()
        ("orphan-dir" in h.storage.stagingUuids()) shouldBe false
        h.coordinator.start()
        advanceUntilIdle()
        h.status(id) shouldBe JobStatus.COMPLETED
        // Startup and the finished job each sweep unused folder grants (least privilege).
        (h.locations.sweeps >= 2) shouldBe true
    }

    /** Regression (manual test M12): relaunch after force-stop crashed with "job is already running". */
    @Test
    fun `a job submitted before start waits for start and runs exactly once`() = runTest {
        val h = Harness(this)
        h.engine.downloadHandler = h::completes
        val id = h.enqueue()
        h.manager.resume(id)
        h.coordinator.submit(id)
        advanceUntilIdle()
        h.engine.downloadCalls shouldBe emptyList()
        h.status(id) shouldBe JobStatus.QUEUED

        h.coordinator.start()
        h.coordinator.start()
        h.coordinator.submit(id)
        advanceUntilIdle()
        h.engine.downloadCalls.size shouldBe 1
        h.status(id) shouldBe JobStatus.COMPLETED
    }
}
