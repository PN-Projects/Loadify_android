package io.loadify.app

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import io.kotest.matchers.shouldBe
import io.loadify.core.algo.media.QualityLadder
import io.loadify.core.algo.url.WebUrl
import io.loadify.core.data.repository.JobRepository
import io.loadify.core.data.settings.SettingsRepository
import io.loadify.core.download.DownloadManager
import io.loadify.core.download.DownloadStartup
import io.loadify.core.download.ProbeRepository
import io.loadify.core.model.Outcome
import io.loadify.core.model.download.JobStatus
import io.loadify.core.model.getOrNull
import io.loadify.core.model.media.AudioFormat
import io.loadify.core.model.media.FormatSelection
import io.loadify.core.model.media.MediaKind
import io.loadify.core.model.media.ProbeResult
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * One real download end to end with its notification: the real Hilt
 * graph (resolver, engine, coordinator, runner, foreground service, MediaStore, Room) downloads
 * a public video's audio. Live network; run with `-Ploadify.liveSmoke`.
 */
@LiveEndToEnd
@HiltAndroidTest
class EndToEndDownloadTest {
    @get:Rule
    val hilt = HiltAndroidRule(this)

    @Inject lateinit var probes: ProbeRepository

    @Inject lateinit var downloads: DownloadManager

    @Inject lateinit var jobs: JobRepository

    @Inject lateinit var settings: SettingsRepository

    @Inject lateinit var startup: DownloadStartup

    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun setUp() {
        hilt.inject()
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        runBlocking { settings.update { it.copy(wifiOnly = false) } }
        startup.onAppStart()
    }

    @Test
    fun pasteProbeDownloadSaveAndNotify() = runBlocking<Unit> {
        val url = requireNotNull(WebUrl.parse("https://youtu.be/jNQXAC9IVRw"))
        val probe = when (val result = probes.probe(url)) {
            is Outcome.Ok -> result.value as ProbeResult.Single
            is Outcome.Err -> error("probe failed: ${result.error.code} ${result.error.detail}")
        }
        val ladder = QualityLadder.build(probe.info.formats, probe.info.durationSec)
        val m4a = ladder.audio.first { it.audioFormat == AudioFormat.M4A }
        val selection = FormatSelection(
            kind = MediaKind.AUDIO,
            qualityLabel = m4a.label,
            audioFormatId = m4a.audioFormatId,
            audioFormat = AudioFormat.M4A,
            estimatedBytes = m4a.sizeBytes,
        )
        val id = requireNotNull(downloads.enqueue(probe, selection).getOrNull())

        val done = withTimeout(TIMEOUT_MS) { jobs.observe(id).first { it?.status?.isTerminal == true } }
        Log.i(TAG, "RESULT | e2e | ${done?.status} ${done?.finalName} ${done?.error?.code} ${done?.error?.detail}")
        done?.status shouldBe JobStatus.COMPLETED

        val uri = requireNotNull(done?.finalUri).toUri()
        val exists = context.contentResolver.query(uri, null, null, null, null)?.use { it.moveToFirst() }
        exists shouldBe true
        val notified = context.getSystemService(NotificationManager::class.java).activeNotifications
            .any { it.notification.channelId == "downloads_done" }
        Log.i(TAG, "RESULT | e2e notification | $notified")
        notified shouldBe true
        context.contentResolver.delete(uri, null, null)
    }

    private companion object {
        const val TAG = "LiveSmoke"
        const val TIMEOUT_MS = 300_000L
    }
}
