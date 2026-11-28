package io.loadify.core.engine.internal

import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.flatMap
import io.loadify.core.model.outcomeOf
import io.loadify.core.model.settings.EngineChannel
import io.loadify.core.model.settings.EngineVersion
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Safe yt-dlp self-update. Unlike the library's updater it:
 *
 * - verifies the binary's SHA-256 against the release's `SHA2-256SUMS` and refuses unverified files;
 * - keeps the previous binary as a backup until the new one passes a `--version` self-test,
 *   and restores it otherwise, so a bad update can never brick downloads;
 * - streams to a temp file in the same directory and swaps with renames (atomic on one volume).
 *
 * Must be called with no engine process running (the engine enforces this).
 *
 * @param binary the installed yt-dlp file that the library executes.
 */
internal class EngineUpdater(
    private val client: OkHttpClient,
    private val binary: File,
    private val apiBase: String = GITHUB_API,
) {
    suspend fun update(
        channel: EngineChannel,
        currentVersion: String?,
        selfTest: suspend () -> String?,
    ): Outcome<EngineVersion, AppError> =
        fetchText(apiBase + repoPath(channel)).flatMap(ReleaseInfo::parse).flatMap { release ->
            if (currentVersion != null && release.tag == currentVersion) {
                Outcome.Ok(EngineVersion(previous = currentVersion, current = currentVersion, updated = false))
            } else {
                verifiedAsset(release).flatMap { (url, sha256) -> install(url, sha256, currentVersion, selfTest) }
            }
        }

    /** The binary URL and its expected SHA-256; a release without checksums is refused. */
    private suspend fun verifiedAsset(release: ReleaseInfo): Outcome<Pair<String, String>, AppError> {
        val binaryUrl = release.assets[ReleaseInfo.BINARY_ASSET]
        val sumsUrl = release.assets[ReleaseInfo.CHECKSUM_ASSET]
        if (binaryUrl == null || sumsUrl == null) return failed("release lacks the engine or its checksums")
        return fetchText(sumsUrl).flatMap { sums ->
            ReleaseInfo.checksumFor(sums, ReleaseInfo.BINARY_ASSET)
                ?.let { Outcome.Ok(binaryUrl to it) }
                ?: failed("no checksum for the engine")
        }
    }

    private suspend fun install(
        url: String,
        expectedSha256: String,
        currentVersion: String?,
        selfTest: suspend () -> String?,
    ): Outcome<EngineVersion, AppError> {
        val dir = binary.parentFile ?: return failed("engine directory missing")
        val staged = File(dir, "${binary.name}.new")
        val backup = File(dir, "${binary.name}.bak")
        return try {
            download(url, staged)
                .flatMap { actual ->
                    val matches = MessageDigest.isEqual(actual.toByteArray(), expectedSha256.toByteArray())
                    if (matches) swapIn(staged, backup) else failed("checksum mismatch")
                }
                .flatMap { selfTestOrRollback(backup, currentVersion, selfTest) }
        } finally {
            staged.delete()
        }
    }

    /** Moves the current binary to [backup] and [staged] into place; undoes the move on failure. */
    private fun swapIn(staged: File, backup: File): Outcome<Unit, AppError> {
        backup.delete()
        if (binary.exists() && !binary.renameTo(backup)) return failed("could not back up current engine")
        if (staged.renameTo(binary)) return Outcome.Ok(Unit)
        backup.renameTo(binary)
        return failed("could not install new engine")
    }

    /** Keeps the new binary only if it reports a version; otherwise restores [backup]. */
    private suspend fun selfTestOrRollback(
        backup: File,
        previous: String?,
        selfTest: suspend () -> String?,
    ): Outcome<EngineVersion, AppError> {
        val newVersion = selfTest()
        if (newVersion == null) {
            binary.delete()
            backup.renameTo(binary)
            return failed("new engine failed its self-test; previous version restored")
        }
        backup.delete()
        return Outcome.Ok(EngineVersion(previous = previous, current = newVersion, updated = true))
    }

    private suspend fun fetchText(url: String): Outcome<String, AppError> = outcomeOf(AppErrorMapper::fromThrowable) {
        val request = Request.Builder().url(url).header("Accept", "application/vnd.github+json").build()
        client.newCall(request).awaitResponse().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} from ${response.request.url.host}")
            runInterruptible { response.body.string() }
        }
    }

    /** Streams [url] into [target] while hashing; returns the lowercase hex SHA-256. O(size). */
    private suspend fun download(url: String, target: File): Outcome<String, AppError> =
        outcomeOf(AppErrorMapper::fromThrowable) {
            client.newCall(Request.Builder().url(url).build()).awaitResponse().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code} downloading engine")
                runInterruptible {
                    val digest = MessageDigest.getInstance("SHA-256")
                    var total = 0L
                    response.body.byteStream().use { input ->
                        FileOutputStream(target).use { out ->
                            val buffer = ByteArray(BUFFER_BYTES)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                total += n
                                if (total > MAX_BINARY_BYTES) throw IOException("engine binary larger than expected")
                                digest.update(buffer, 0, n)
                                out.write(buffer, 0, n)
                            }
                            out.fd.sync()
                        }
                    }
                    digest.digest().joinToString("") { "%02x".format(it) }
                }
            }
        }

    private fun failed(detail: String): Outcome<Nothing, AppError> = Outcome.Err(
        AppError.EngineUpdateFailed(detail = detail),
    )

    companion object {
        const val GITHUB_API = "https://api.github.com"
        private const val BUFFER_BYTES = 64 * 1024
        private const val MAX_BINARY_BYTES = 64L * 1024 * 1024

        fun repoPath(channel: EngineChannel): String = when (channel) {
            EngineChannel.STABLE -> "/repos/yt-dlp/yt-dlp/releases/latest"
            EngineChannel.NIGHTLY -> "/repos/yt-dlp/yt-dlp-nightly-builds/releases/latest"
        }
    }
}
