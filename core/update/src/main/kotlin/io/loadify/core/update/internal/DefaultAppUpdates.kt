package io.loadify.core.update.internal

import android.content.Intent
import io.loadify.core.algo.update.ReleaseAssets
import io.loadify.core.algo.update.ReleaseNotes
import io.loadify.core.algo.update.ReleaseVersion
import io.loadify.core.algo.update.UpdatePolicy
import io.loadify.core.algo.url.GitHubHosts
import io.loadify.core.data.di.ApplicationScope
import io.loadify.core.data.settings.SettingsRepository
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.AppBuildInfo
import io.loadify.core.model.common.AppDispatchers
import io.loadify.core.model.common.AppLogger
import io.loadify.core.model.common.Clock
import io.loadify.core.model.settings.Settings
import io.loadify.core.update.AppRelease
import io.loadify.core.update.AppUpdates
import io.loadify.core.update.ReleaseApk
import io.loadify.core.update.UpdateState
import java.io.File
import java.net.URI
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The update pipeline (state diagram on [UpdateState]).
 *
 * Concurrency: every command and every installer status runs on one serial dispatcher, so state
 * transitions never interleave. Long work (checksums, download, hashing, installer IO) runs in a
 * child [Job] that switches to the IO dispatcher and can be cancelled; only download progress is
 * written from the IO thread, through an atomic [MutableStateFlow.update] that touches nothing
 * but the progress of the same release.
 *
 * Trust chain before anything reaches Android's installer:
 * 1. metadata and files come over HTTPS from GitHub's release hosts only (network interceptor);
 * 2. the file's SHA-256 equals the release's `SHA256SUMS.txt` entry and GitHub's asset digest
 *    (whichever are published; both must agree, at least one is required);
 * 3. the APK's package, versionCode and signing key match this app ([ApkVerification]).
 */
@Singleton
internal class DefaultAppUpdates @Inject constructor(
    private val source: ReleaseSource,
    private val downloader: ApkDownloader,
    private val inspector: ApkInspector,
    private val installer: InstallGateway,
    private val bus: InstallStatusBus,
    private val settings: SettingsRepository,
    private val build: AppBuildInfo,
    @SupportedAbis private val abis: List<String>,
    @UpdateDir private val dir: File,
    private val clock: Clock,
    private val logger: AppLogger,
    private val dispatchers: AppDispatchers,
    @ApplicationScope appScope: CoroutineScope,
) : AppUpdates {

    private val scope = CoroutineScope(
        SupervisorJob(appScope.coroutineContext[Job]) + dispatchers.default.limitedParallelism(1),
    )
    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    private val promptChannel = Channel<AppRelease>(Channel.CONFLATED)
    private val confirmChannel = Channel<Intent>(Channel.CONFLATED)

    /** The running download/verify/install job, if any. Touched only on the serial dispatcher. */
    private var work: Job? = null

    /** An APK verified in this process, so a cancelled install can restart without re-downloading. */
    private var verified: Pair<AppRelease, File>? = null

    override val state: StateFlow<UpdateState> = mutableState.asStateFlow()
    override val prompts: Flow<AppRelease> = promptChannel.receiveAsFlow()
    override val installConfirmations: Flow<Intent> = confirmChannel.receiveAsFlow()
    override val releasesPageUrl: String get() = build.releasesPageUrl

    init {
        scope.launch { bus.statuses.collect(::onInstallStatus) }
        scope.launch { housekeeping() }
    }

    override fun checkAutomatically() {
        scope.launch {
            if (isBusy()) return@launch
            val current = settings.settings.first()
            if (!current.appUpdateAutoCheck) return@launch
            if (!UpdatePolicy.isCheckDue(clock.nowMillis(), current.appUpdateLastCheck)) return@launch
            check(manual = false, current)
        }
    }

    override fun checkNow() {
        scope.launch {
            if (!isBusy()) check(manual = true, settings.settings.first())
        }
    }

    override fun reopenPrompt() {
        scope.launch { mutableState.value.release?.let(promptChannel::trySend) }
    }

    override fun update() {
        scope.launch {
            val st = mutableState.value
            val release = when (st) {
                is UpdateState.Available, is UpdateState.NeedsInstallPermission,
                is UpdateState.ReadyToInstall, is UpdateState.Installing, is UpdateState.Failed,
                -> st.release

                else -> null
            } ?: return@launch
            proceed(release)
        }
    }

    override fun later() {
        scope.launch {
            val release = mutableState.value.release ?: return@launch
            val until = clock.nowMillis() + UpdatePolicy.SNOOZE_MS
            settings.update { it.copy(appUpdateSnoozedVersion = release.version, appUpdateSnoozedUntil = until) }
                .let { if (it is Outcome.Err) logger.warn(TAG, "could not save snooze: ${it.error}") }
        }
    }

    override fun cancel() {
        scope.launch {
            val st = mutableState.value
            if (st !is UpdateState.Downloading && st !is UpdateState.Verifying) return@launch
            val release = st.release ?: return@launch
            work?.cancelAndJoin()
            work = null
            mutableState.value = UpdateState.Available(release)
        }
    }

    override fun onAppResumed() {
        scope.launch {
            val st = mutableState.value
            // Back from "Install unknown apps": carry on if the person allowed it.
            if (st is UpdateState.NeedsInstallPermission && installer.canInstall()) proceed(st.release)
        }
    }

    override fun installPermissionSettings(): Intent = installer.permissionSettings()

    // --- check ---

    private fun isBusy(): Boolean = when (mutableState.value) {
        UpdateState.Checking, is UpdateState.Downloading, is UpdateState.Verifying, is UpdateState.Installing -> true
        else -> false
    }

    private suspend fun check(manual: Boolean, current: Settings) {
        val before = mutableState.value
        mutableState.value = UpdateState.Checking
        when (val result = source.latest()) {
            is Outcome.Err -> {
                // Offline isn't a real attempt; anything GitHub answered (even an error) counts,
                // so a failing endpoint is asked at most once a day.
                if (result.error !is AppError.NoNetwork) recordCheck()
                logger.warn(TAG, "update check failed: ${result.error}")
                mutableState.value = if (manual) UpdateState.Failed(result.error, null) else quiet(before)
            }

            is Outcome.Ok -> {
                recordCheck()
                onLatest(result.value, manual, current, before)
            }
        }
    }

    private fun onLatest(latest: LatestRelease?, manual: Boolean, current: Settings, before: UpdateState) {
        val version = latest?.let { ReleaseVersion.parseTag(it.tag) }
        if (latest != null && version == null) {
            val error = AppError.UpdateCheckFailed(detail = "unrecognised release tag")
            logger.warn(TAG, "latest release tag is not MAJOR.MINOR.PATCH")
            mutableState.value = if (manual) UpdateState.Failed(error, null) else quiet(before)
            return
        }
        if (latest == null || version == null || version.versionCode <= build.versionCode) {
            mutableState.value = UpdateState.UpToDate(build.versionName)
            return
        }
        val release = toRelease(latest, version)
        val verifiedRelease = verified?.first
        mutableState.value = if (verifiedRelease == release) {
            UpdateState.ReadyToInstall(release)
        } else {
            UpdateState.Available(release)
        }
        val snoozed = UpdatePolicy.isSnoozed(
            release.version,
            current.appUpdateSnoozedVersion,
            current.appUpdateSnoozedUntil,
            clock.nowMillis(),
        )
        if (manual || !snoozed) promptChannel.trySend(release)
    }

    /** After a failed automatic check, keep what was shown before rather than an error nobody asked for. */
    private fun quiet(before: UpdateState): UpdateState = before.takeUnless { it == UpdateState.Checking }
        ?: UpdateState.Idle

    private suspend fun recordCheck() {
        val now = clock.nowMillis()
        settings.update { it.copy(appUpdateLastCheck = now) }
            .let { if (it is Outcome.Err) logger.warn(TAG, "could not save check time: ${it.error}") }
    }

    /** O(n) in the asset count. */
    private fun toRelease(latest: LatestRelease, version: ReleaseVersion): AppRelease {
        val apkName = ReleaseAssets.pickApk(latest.assets.map { it.name }, version, abis)
        val apk = latest.assets.firstOrNull { it.name == apkName }
        val sums = latest.assets.firstOrNull { it.name == ReleaseAssets.CHECKSUMS }
        // The page is opened in a browser: only ever a GitHub URL.
        val page = latest.pageUrl.takeIf { url -> hostOf(url)?.let(GitHubHosts::isReleaseHost) == true }
            ?: build.releasesPageUrl
        return AppRelease(
            version = version.toString(),
            versionCode = version.versionCode,
            notes = latest.notes,
            highlights = ReleaseNotes.highlights(latest.notes),
            pageUrl = page,
            apk = apk?.let { ReleaseApk(it.name, it.url, it.size, ReleaseAssets.digestSha256(it.digest)) },
            checksumsUrl = sums?.url,
        )
    }

    // --- update ---

    private suspend fun proceed(release: AppRelease) {
        if (work?.isActive == true) return
        val apk = release.apk ?: run {
            mutableState.value = UpdateState.Failed(AppError.UpdateNoApk(detail = "no APK for $abis"), release)
            return
        }
        if (!installer.canInstall()) {
            mutableState.value = UpdateState.NeedsInstallPermission(release)
            return
        }
        work = scope.launch {
            try {
                val ready = verified?.takeIf { (r, file) -> r == release && file.exists() }?.second
                    ?: downloadAndVerify(release, apk)
                    ?: return@launch
                install(release, ready)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Defensive: file-system surprises (rename, listFiles) must still end in a state.
                logger.error(TAG, "update failed unexpectedly", e)
                mutableState.value =
                    UpdateState.Failed(AppError.UpdateInstallFailed(e, e.javaClass.simpleName), release)
            }
        }
    }

    /** Returns the verified APK, or null after moving to [UpdateState.Failed]. */
    private suspend fun downloadAndVerify(release: AppRelease, apk: ReleaseApk): File? {
        val part = File(dir, apk.name + PART_SUFFIX)
        val final = File(dir, apk.name)
        withContext(dispatchers.io) {
            dir.mkdirs()
            // Only this release's files may stay; older partials would just take space.
            dir.listFiles()?.filter { it != part && it != final }?.forEach { it.delete() }
        }
        mutableState.value = UpdateState.Downloading(release, part.length(), apk.sizeBytes)
        val expected = when (val e = expectedSha256(release, apk)) {
            is Outcome.Err -> return fail(e.error, release)
            is Outcome.Ok -> e.value
        }
        if (!final.exists()) download(release, apk, part, final)?.let { return fail(it, release) }
        mutableState.value = UpdateState.Verifying(release)
        val problem = withContext(dispatchers.io) {
            val actual = OkHttpApkDownloader.sha256Of(final)
            if (!MessageDigest.isEqual(actual.toByteArray(), expected.toByteArray())) {
                AppError.UpdateVerifyFailed(detail = "SHA-256 does not match the published checksum")
            } else {
                ApkVerification.check(
                    inspector.inspect(final),
                    inspector.installed(),
                    build.applicationId,
                    release.versionCode,
                )
            }
        }
        if (problem != null) {
            withContext(dispatchers.io) { final.delete() }
            logger.warn(TAG, "update ${release.version} rejected: ${problem.detail}")
            return fail(problem, release)
        }
        verified = release to final
        mutableState.value = UpdateState.ReadyToInstall(release)
        return final
    }

    /** Downloads (resuming [part]) and moves the complete file to [final]; the error, or null. */
    private suspend fun download(release: AppRelease, apk: ReleaseApk, part: File, final: File): AppError? {
        val downloaded = withContext(dispatchers.io) {
            downloader.download(apk.downloadUrl, part, apk.sizeBytes) { bytes -> progress(release, bytes) }
        }
        return when {
            downloaded is Outcome.Err -> downloaded.error

            !withContext(dispatchers.io) { part.renameTo(final) } ->
                AppError.UpdateInstallFailed(detail = "could not finish the download")

            else -> null
        }
    }

    /**
     * The SHA-256 the APK must have: from `SHA256SUMS.txt` and/or GitHub's asset digest. When both
     * exist they must agree; when neither does the release is refused.
     */
    private suspend fun expectedSha256(release: AppRelease, apk: ReleaseApk): Outcome<String, AppError> {
        val fromSums = release.checksumsUrl?.let { url ->
            when (val text = source.text(url)) {
                is Outcome.Err -> return text

                is Outcome.Ok -> ReleaseAssets.parseChecksums(text.value)[apk.name]
                    ?: return Outcome.Err(AppError.UpdateVerifyFailed(detail = "no checksum listed for ${apk.name}"))
            }
        }
        val fromDigest = apk.sha256
        return when {
            fromSums != null && fromDigest != null && fromSums != fromDigest ->
                Outcome.Err(AppError.UpdateVerifyFailed(detail = "published checksums disagree"))

            fromSums != null -> Outcome.Ok(fromSums)

            fromDigest != null -> Outcome.Ok(fromDigest)

            else -> Outcome.Err(AppError.UpdateVerifyFailed(detail = "release publishes no checksum"))
        }
    }

    /** Called from the IO thread; only advances the progress of the same release's download. */
    private fun progress(release: AppRelease, bytes: Long) {
        mutableState.update { st ->
            if (st is UpdateState.Downloading && st.release == release && bytes != st.downloadedBytes) {
                st.copy(downloadedBytes = bytes)
            } else {
                st
            }
        }
    }

    private suspend fun install(release: AppRelease, apk: File) {
        mutableState.value = UpdateState.Installing(release)
        withContext(dispatchers.io) { installer.abandonStaleSessions() }
        val result = withContext(dispatchers.io) { installer.install(apk) }
        if (result is Outcome.Err) fail(result.error, release)
    }

    private fun onInstallStatus(status: InstallStatus) {
        val st = mutableState.value
        val release = st.release
        when (status) {
            is InstallStatus.NeedsConfirmation -> if (st is UpdateState.Installing) {
                confirmChannel.trySend(
                    status.confirm,
                )
            }

            // Normally the process is replaced before this arrives; if not, the update is done.
            InstallStatus.Success -> {
                verified = null
                mutableState.value = UpdateState.Idle
            }

            InstallStatus.Aborted -> if (st is UpdateState.Installing) {
                mutableState.value =
                    UpdateState.ReadyToInstall(st.release)
            }

            is InstallStatus.Failure -> if (st is UpdateState.Installing || st is UpdateState.ReadyToInstall) {
                logger.warn(TAG, "installer failed with status ${status.code}")
                verified?.second?.delete()
                verified = null
                val detail =
                    "installer status ${status.code}" + (status.message?.let { ": ${it.take(MAX_DETAIL)}" } ?: "")
                mutableState.value = UpdateState.Failed(AppError.UpdateInstallFailed(detail = detail), release)
            }
        }
    }

    private fun fail(error: AppError, release: AppRelease): File? {
        mutableState.value = UpdateState.Failed(error, release)
        return null
    }

    /** At start: drop files of releases not newer than this build, and our stale installer sessions. */
    private suspend fun housekeeping() = withContext(dispatchers.io) {
        try {
            dir.listFiles()?.forEach { file ->
                val version = FILE_VERSION.matchEntire(file.name)?.groupValues?.get(1)?.let(ReleaseVersion::parseTag)
                if (version == null || version.versionCode <= build.versionCode) file.delete()
            }
            installer.abandonStaleSessions()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Best effort: leftovers only cost space and are retried on the next start.
            logger.warn(TAG, "update housekeeping failed", e)
        }
    }

    private fun hostOf(url: String): String? = runCatching { URI(url) }.getOrNull()
        ?.takeIf { it.scheme == "https" }?.host

    private companion object {
        const val TAG = "AppUpdates"
        const val PART_SUFFIX = ".part"
        const val MAX_DETAIL = 200
        val FILE_VERSION = Regex("""Loadify-(\d+\.\d+\.\d+)-[\w-]+\.apk(?:\.part)?""")
    }
}
