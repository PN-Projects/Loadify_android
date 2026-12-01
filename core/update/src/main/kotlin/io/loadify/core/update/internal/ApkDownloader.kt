package io.loadify.core.update.internal

import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.outcomeOf
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** Downloads an APK to a file and returns its SHA-256. Fakeable for tests. */
internal fun interface ApkDownloader {
    /**
     * Downloads [url] into [target], resuming from bytes already in it.
     *
     * @param expectedSize exact size GitHub published; more or fewer bytes is an error.
     * @param onProgress bytes in [target] so far; called from the download thread.
     * @return the lowercase hex SHA-256 of the complete file.
     */
    suspend fun download(
        url: String,
        target: File,
        expectedSize: Long,
        onProgress: (Long) -> Unit,
    ): Outcome<String, AppError>
}

/**
 * Resumable, size-capped download. The hash is computed over the finished file on disk, not the
 * stream, so it covers exactly the bytes that will be installed, however many attempts wrote them.
 *
 * Resume: with `n` bytes already in [target] it asks for `Range: bytes=n-`. A `206` whose
 * `Content-Range` starts at `n` is appended; a `200` means the server ignored the range and the
 * file restarts from zero; a `416` (stale partial) restarts once from zero. Cancellation
 * interrupts the copy and keeps the partial file for the next attempt.
 *
 * Time O(size) (one write pass, one hash pass); memory O(buffer).
 */
internal class OkHttpApkDownloader(private val client: OkHttpClient) : ApkDownloader {

    override suspend fun download(
        url: String,
        target: File,
        expectedSize: Long,
        onProgress: (Long) -> Unit,
    ): Outcome<String, AppError> = outcomeOf(::errorOf) {
        if (expectedSize <= 0 || expectedSize > MAX_APK_BYTES) throw IOException("implausible APK size $expectedSize")
        if (target.length() > expectedSize) target.delete()
        attempt(url, target, expectedSize, onProgress, allowRestart = true)
    }

    private suspend fun attempt(
        url: String,
        target: File,
        expectedSize: Long,
        onProgress: (Long) -> Unit,
        allowRestart: Boolean,
    ): String {
        val have = if (target.exists()) target.length() else 0L
        if (have == expectedSize) return runInterruptible { sha256Of(target) }
        val request = Request.Builder().url(url)
            .header("Accept", "application/octet-stream")
            .apply { if (have > 0) header("Range", "bytes=$have-") }
            .build()
        val restart = client.newCall(request).awaitResponse().use { response ->
            when {
                response.code == HTTP_RANGE_NOT_SATISFIABLE && allowRestart -> true

                !response.isSuccessful -> throw HttpStatusException(response.code)

                else -> {
                    val append = have > 0 && response.code == HTTP_PARTIAL && rangeStart(response) == have
                    if (response.code == HTTP_PARTIAL && !append) throw IOException("unexpected Content-Range")
                    runInterruptible { copy(response, target, append, expectedSize, onProgress) }
                    false
                }
            }
        }
        if (!restart) return runInterruptible { sha256Of(target) }
        target.delete()
        return attempt(url, target, expectedSize, onProgress, allowRestart = false)
    }

    /** Streams the body into [target] (appending or truncating), enforcing [expectedSize]. */
    private fun copy(
        response: Response,
        target: File,
        append: Boolean,
        expectedSize: Long,
        onProgress: (Long) -> Unit,
    ) {
        val start = if (append) target.length() else 0L
        val total = response.body.byteStream().use { input ->
            FileOutputStream(target, append).use { out ->
                pump(input, out, start, expectedSize, onProgress).also {
                    out.flush()
                    out.fd.sync()
                }
            }
        }
        if (total != expectedSize) throw IOException("download ended at $total of $expectedSize bytes")
    }

    /** Copies [input] to [out] counting from [start]; never lets the file grow past [limit]. */
    private fun pump(
        input: InputStream,
        out: OutputStream,
        start: Long,
        limit: Long,
        onProgress: (Long) -> Unit,
    ): Long {
        var total = start
        val buffer = ByteArray(BUFFER_BYTES)
        var n = input.read(buffer)
        while (n >= 0) {
            total += n
            if (total > limit) throw IOException("download larger than published size")
            out.write(buffer, 0, n)
            onProgress(total)
            n = input.read(buffer)
        }
        return total
    }

    private fun errorOf(e: Throwable): AppError =
        updateErrorOf(e) { cause, detail -> AppError.UpdateInstallFailed(cause, "download failed: $detail") }

    companion object {
        /** Release APKs are ~60-80 MB; anything far larger is not ours. */
        const val MAX_APK_BYTES = 300L * 1024 * 1024
        private const val BUFFER_BYTES = 64 * 1024
        private const val HTTP_PARTIAL = 206
        private const val HTTP_RANGE_NOT_SATISFIABLE = 416
        private val CONTENT_RANGE = Regex("""bytes (\d+)-\d+/(?:\d+|\*)""")

        private fun rangeStart(response: Response): Long? =
            response.header("Content-Range")?.let {
                CONTENT_RANGE.matchEntire(it.trim())
            }?.groupValues?.get(1)?.toLongOrNull()

        /** Lowercase hex SHA-256 of [file]. O(size). */
        fun sha256Of(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buffer = ByteArray(BUFFER_BYTES)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
