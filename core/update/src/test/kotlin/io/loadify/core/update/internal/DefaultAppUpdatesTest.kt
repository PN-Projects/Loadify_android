package io.loadify.core.update.internal

import android.content.Intent
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.loadify.core.algo.update.UpdatePolicy
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.AppBuildInfo
import io.loadify.core.model.common.AppLogger
import io.loadify.core.model.settings.Settings
import io.loadify.core.testing.FakeClock
import io.loadify.core.testing.FakeSettingsRepository
import io.loadify.core.testing.testAppDispatchers
import io.loadify.core.update.AppRelease
import io.loadify.core.update.UpdateState
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DefaultAppUpdatesTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val apkBytes = ByteArray(4_096) { (it % 97).toByte() }
    private val apkSha = sha(apkBytes)
    private val apkName = "Loadify-1.2.0-x86_64.apk"
    private val key = "release-key"

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
        "%02x".format(it)
    }

    private fun latest(
        tag: String = "v1.2.0",
        digest: String? = "sha256:$apkSha",
        withApk: Boolean = true,
    ) = LatestRelease(
        tag = tag,
        pageUrl = "https://github.com/o/r/releases/tag/$tag",
        notes = "## What's Changed\n* fix: faster downloads by @a in https://github.com/o/r/pull/3",
        assets = listOfNotNull(
            LatestRelease.Asset(apkName, "https://github.com/o/r/$apkName", apkBytes.size.toLong(), digest)
                .takeIf { withApk },
            LatestRelease.Asset("SHA256SUMS.txt", "https://github.com/o/r/SHA256SUMS.txt", 100, null),
        ),
    )

    private class FakeSource(var latest: Outcome<LatestRelease?, AppError>, var sums: Outcome<String, AppError>) :
        ReleaseSource {
        var latestCalls = 0
        override suspend fun latest(): Outcome<LatestRelease?, AppError> = latest.also { latestCalls++ }
        override suspend fun text(url: String): Outcome<String, AppError> = sums
    }

    private inner class FakeDownloader : ApkDownloader {
        var calls = 0
        var bytes = apkBytes
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun download(
            url: String,
            target: File,
            expectedSize: Long,
            onProgress: (Long) -> Unit,
        ): Outcome<String, AppError> {
            calls++
            target.writeBytes(bytes.copyOfRange(0, bytes.size / 2))
            onProgress(target.length())
            gate?.await()
            target.writeBytes(bytes)
            onProgress(target.length())
            return Outcome.Ok(sha(bytes))
        }
    }

    private class FakeInspector(var apk: ApkIdentity?, var installed: ApkIdentity?) : ApkInspector {
        override fun inspect(apk: File): ApkIdentity? = this.apk
        override fun installed(): ApkIdentity? = installed
    }

    private class FakeInstaller(var allowed: Boolean = true) : InstallGateway {
        val installed = mutableListOf<File>()
        var abandoned = 0
        var result: Outcome<Unit, AppError> = Outcome.Ok(Unit)
        override fun canInstall(): Boolean = allowed
        override fun permissionSettings(): Intent = Intent("settings")
        override suspend fun install(apk: File): Outcome<Unit, AppError> = result.also { installed += apk }
        override fun abandonStaleSessions() {
            abandoned++
        }
    }

    private val silent = object : AppLogger {
        override fun debug(tag: String, message: String) = Unit
        override fun info(tag: String, message: String) = Unit
        override fun warn(tag: String, message: String, error: Throwable?) = Unit
        override fun error(tag: String, message: String, error: Throwable?) = Unit
    }

    private inner class Harness(scope: TestScope, settings: Settings = Settings()) {
        val clock = FakeClock()
        val settingsRepo = FakeSettingsRepository(settings)
        val source = FakeSource(Outcome.Ok(latest()), Outcome.Ok("$apkSha  $apkName\n"))
        val downloader = FakeDownloader()
        val inspector = FakeInspector(
            apk = ApkIdentity("io.loadify", 10_200, setOf(key), setOf(key)),
            installed = ApkIdentity("io.loadify", 10_001, setOf(key), setOf(key)),
        )
        val installer = FakeInstaller()
        val bus = InstallStatusBus()
        val dir = File(temp.root, "updates")
        val updates by lazy {
            DefaultAppUpdates(
                source, downloader, inspector, installer, bus, settingsRepo,
                AppBuildInfo("1.0.1", 10_001, "io.loadify", "o/r"),
                abis = listOf("arm64-v8a", "x86_64"),
                dir = dir,
                clock = clock,
                logger = silent,
                dispatchers = testAppDispatchers(StandardTestDispatcher(scope.testScheduler)),
                appScope = scope.backgroundScope,
            )
        }
        val prompts = mutableListOf<AppRelease>()
        val confirmations = mutableListOf<Intent>()

        fun collect(scope: TestScope) {
            // Unconfined: background collectors would otherwise only run between foreground tasks.
            val now = UnconfinedTestDispatcher(scope.testScheduler)
            scope.backgroundScope.launch(now) { updates.prompts.toList(prompts) }
            scope.backgroundScope.launch(now) { updates.installConfirmations.toList(confirmations) }
        }
    }

    private fun TestScope.harness(settings: Settings = Settings()) = Harness(this, settings).also { it.collect(this) }

    // --- checking ---

    @Test
    fun `automatic check finds a newer release and prompts once`() = runTest {
        val h = harness()
        h.updates.checkAutomatically()
        advanceUntilIdle()
        val st = h.updates.state.value
        st.shouldBeInstanceOf<UpdateState.Available>()
        st.release.version shouldBe "1.2.0"
        st.release.versionCode shouldBe 10_200
        st.release.apk?.name shouldBe apkName
        st.release.apk?.sha256 shouldBe apkSha
        st.release.highlights shouldBe listOf("Faster downloads")
        h.prompts.map { it.version } shouldContainExactly listOf("1.2.0")
        h.settingsRepo.current.value.appUpdateLastCheck shouldBe h.clock.nowMillis()
    }

    @Test
    fun `automatic check respects the toggle and the daily interval`() = runTest {
        val off = harness(Settings(appUpdateAutoCheck = false))
        off.updates.checkAutomatically()
        advanceUntilIdle()
        off.source.latestCalls shouldBe 0

        val recent = harness()
        recent.settingsRepo.update { it.copy(appUpdateLastCheck = recent.clock.nowMillis() - 1_000) }
        recent.updates.checkAutomatically()
        advanceUntilIdle()
        recent.source.latestCalls shouldBe 0
        recent.clock.advanceBy(UpdatePolicy.CHECK_INTERVAL_MS)
        recent.updates.checkAutomatically()
        advanceUntilIdle()
        recent.source.latestCalls shouldBe 1
    }

    @Test
    fun `later silences automatic prompts for that release but not manual checks`() = runTest {
        val h = harness()
        h.updates.checkNow()
        advanceUntilIdle()
        h.updates.later()
        advanceUntilIdle()
        h.settingsRepo.current.value.appUpdateSnoozedVersion shouldBe "1.2.0"
        h.clock.advanceBy(UpdatePolicy.CHECK_INTERVAL_MS)
        h.updates.checkAutomatically()
        advanceUntilIdle()
        h.prompts.size shouldBe 1
        h.updates.checkNow()
        advanceUntilIdle()
        h.prompts.size shouldBe 2
        h.clock.advanceBy(UpdatePolicy.SNOOZE_MS)
        h.updates.checkAutomatically()
        advanceUntilIdle()
        h.prompts.size shouldBe 3
        h.updates.reopenPrompt()
        advanceUntilIdle()
        h.prompts.size shouldBe 4
    }

    @Test
    fun `same or older release is up to date`() = runTest {
        val h = harness()
        h.source.latest = Outcome.Ok(latest(tag = "v1.0.1"))
        h.updates.checkNow()
        advanceUntilIdle()
        h.updates.state.value shouldBe UpdateState.UpToDate("1.0.1")
        h.source.latest = Outcome.Ok(null)
        h.updates.checkNow()
        advanceUntilIdle()
        h.updates.state.value shouldBe UpdateState.UpToDate("1.0.1")
        h.prompts.shouldBeEmpty()
    }

    @Test
    fun `failed checks are errors only when the person asked`() = runTest {
        val h = harness()
        h.source.latest = Outcome.Err(AppError.NoNetwork(detail = "offline"))
        h.updates.checkAutomatically()
        advanceUntilIdle()
        h.updates.state.value shouldBe UpdateState.Idle
        h.settingsRepo.current.value.appUpdateLastCheck shouldBe 0L
        h.updates.checkNow()
        advanceUntilIdle()
        h.updates.state.value.shouldBeInstanceOf<UpdateState.Failed>().error.shouldBeInstanceOf<AppError.NoNetwork>()

        h.source.latest = Outcome.Ok(latest(tag = "nightly-2026"))
        h.updates.checkNow()
        advanceUntilIdle()
        h.updates.state.value.shouldBeInstanceOf<UpdateState.Failed>().error
            .shouldBeInstanceOf<AppError.UpdateCheckFailed>()
    }

    @Test
    fun `release page always points at GitHub`() = runTest {
        val h = harness()
        h.source.latest = Outcome.Ok(latest().copy(pageUrl = "https://evil.example/phish"))
        h.updates.checkNow()
        advanceUntilIdle()
        h.updates.state.value.release?.pageUrl shouldBe "https://github.com/o/r/releases/latest"
    }

    // --- updating ---

    private suspend fun TestScope.available(h: Harness) {
        h.updates.checkNow()
        advanceUntilIdle()
        h.updates.state.value.shouldBeInstanceOf<UpdateState.Available>()
    }

    @Test
    fun `verified update goes to the installer and survives a cancelled confirmation`() = runTest {
        val h = harness()
        available(h)
        h.updates.update()
        advanceUntilIdle()
        h.updates.state.value.shouldBeInstanceOf<UpdateState.Installing>()
        h.installer.installed.map { it.name } shouldContainExactly listOf(apkName)
        File(h.dir, apkName).readBytes().contentEquals(apkBytes) shouldBe true

        val confirm = Intent("confirm")
        h.bus.post(InstallStatus.NeedsConfirmation(confirm))
        advanceUntilIdle()
        h.confirmations.map { it.action } shouldContainExactly listOf("confirm")

        h.bus.post(InstallStatus.Aborted)
        advanceUntilIdle()
        h.updates.state.value.shouldBeInstanceOf<UpdateState.ReadyToInstall>()

        h.updates.update()
        advanceUntilIdle()
        h.downloader.calls shouldBe 1
        h.installer.installed.size shouldBe 2

        h.bus.post(InstallStatus.Success)
        advanceUntilIdle()
        h.updates.state.value shouldBe UpdateState.Idle
    }

    @Test
    fun `without install permission the person is sent to settings, then it continues`() = runTest {
        val h = harness()
        h.installer.allowed = false
        available(h)
        h.updates.update()
        advanceUntilIdle()
        h.updates.state.value.shouldBeInstanceOf<UpdateState.NeedsInstallPermission>()
        h.downloader.calls shouldBe 0
        h.updates.installPermissionSettings().action shouldBe "settings"

        h.updates.onAppResumed()
        advanceUntilIdle()
        h.updates.state.value.shouldBeInstanceOf<UpdateState.NeedsInstallPermission>()

        h.installer.allowed = true
        h.updates.onAppResumed()
        advanceUntilIdle()
        h.updates.state.value.shouldBeInstanceOf<UpdateState.Installing>()
    }

    @Test
    fun `no APK for this phone fails with a typed error`() = runTest {
        val h = harness()
        h.source.latest = Outcome.Ok(latest(withApk = false))
        available(h)
        h.updates.state.value.release?.apk.shouldBeNull()
        h.updates.update()
        advanceUntilIdle()
        h.updates.state.value.shouldBeInstanceOf<UpdateState.Failed>().error.shouldBeInstanceOf<AppError.UpdateNoApk>()
    }

    @Test
    fun `a tampered download is rejected and deleted`() = runTest {
        val h = harness()
        available(h)
        h.downloader.bytes = apkBytes.copyOf().also { it[0] = 42 }
        h.updates.update()
        advanceUntilIdle()
        h.updates.state.value.shouldBeInstanceOf<UpdateState.Failed>().error
            .shouldBeInstanceOf<AppError.UpdateVerifyFailed>()
        File(h.dir, apkName).exists() shouldBe false
        h.installer.installed.shouldBeEmpty()
    }

    @Test
    fun `checksum sources must agree and at least one must exist`() = runTest {
        val disagree = harness()
        disagree.source.sums = Outcome.Ok("${"0".repeat(64)}  $apkName\n")
        available(disagree)
        disagree.updates.update()
        advanceUntilIdle()
        disagree.updates.state.value.shouldBeInstanceOf<UpdateState.Failed>().error
            .shouldBeInstanceOf<AppError.UpdateVerifyFailed>()
        disagree.downloader.calls shouldBe 0

        val unlisted = harness()
        unlisted.source.sums = Outcome.Ok("${"0".repeat(64)}  other.apk\n")
        available(unlisted)
        unlisted.updates.update()
        advanceUntilIdle()
        unlisted.updates.state.value.shouldBeInstanceOf<UpdateState.Failed>()

        val digestOnly = harness()
        digestOnly.source.latest = Outcome.Ok(latest().let { it.copy(assets = it.assets.take(1)) })
        available(digestOnly)
        digestOnly.updates.update()
        advanceUntilIdle()
        digestOnly.updates.state.value.shouldBeInstanceOf<UpdateState.Installing>()

        val none = harness()
        none.source.latest = Outcome.Ok(latest(digest = null).let { it.copy(assets = it.assets.take(1)) })
        available(none)
        none.updates.update()
        advanceUntilIdle()
        none.updates.state.value.shouldBeInstanceOf<UpdateState.Failed>().error
            .shouldBeInstanceOf<AppError.UpdateVerifyFailed>()
    }

    @Test
    fun `an APK signed with another key never reaches the installer`() = runTest {
        val h = harness()
        h.inspector.apk = ApkIdentity("io.loadify", 10_200, setOf("other"), setOf("other"))
        available(h)
        h.updates.update()
        advanceUntilIdle()
        val error = h.updates.state.value.shouldBeInstanceOf<UpdateState.Failed>().error
        error.shouldBeInstanceOf<AppError.UpdateKeyMismatch>()
        error.retryable shouldBe false
        File(h.dir, apkName).exists() shouldBe false
        h.installer.installed.shouldBeEmpty()
    }

    @Test
    fun `installer failures are reported and the file removed`() = runTest {
        val h = harness()
        available(h)
        h.updates.update()
        advanceUntilIdle()
        h.bus.post(InstallStatus.Failure(code = 5, message = "INSTALL_FAILED_UPDATE_INCOMPATIBLE"))
        advanceUntilIdle()
        h.updates.state.value.shouldBeInstanceOf<UpdateState.Failed>().error
            .shouldBeInstanceOf<AppError.UpdateInstallFailed>()
        File(h.dir, apkName).exists() shouldBe false

        val refused = harness()
        refused.installer.result = Outcome.Err(AppError.UpdateInstallFailed(detail = "session"))
        available(refused)
        refused.updates.update()
        advanceUntilIdle()
        refused.updates.state.value.shouldBeInstanceOf<UpdateState.Failed>()
    }

    @Test
    fun `cancel stops the download and keeps the partial file`() = runTest {
        val h = harness()
        available(h)
        h.downloader.gate = CompletableDeferred()
        h.updates.update()
        advanceUntilIdle()
        val downloading = h.updates.state.value.shouldBeInstanceOf<UpdateState.Downloading>()
        downloading.downloadedBytes shouldBe apkBytes.size / 2L
        downloading.percent shouldBe 50
        h.updates.cancel()
        advanceUntilIdle()
        h.updates.state.value.shouldBeInstanceOf<UpdateState.Available>()
        File(h.dir, "$apkName.part").length() shouldBe apkBytes.size / 2L
        h.installer.installed.shouldBeEmpty()
    }

    @Test
    fun `start-up removes files of releases that are not newer`() = runTest {
        val h = harness()
        h.dir.mkdirs()
        val stale = File(h.dir, "Loadify-1.0.1-x86_64.apk").apply { writeText("old") }
        val junk = File(h.dir, "random.bin").apply { writeText("?") }
        val pending = File(h.dir, "Loadify-1.2.0-x86_64.apk.part").apply { writeText("keep") }
        h.updates.state.value shouldBe UpdateState.Idle
        advanceUntilIdle()
        stale.exists() shouldBe false
        junk.exists() shouldBe false
        pending.exists() shouldBe true
        h.installer.abandoned shouldBe 1
    }
}
