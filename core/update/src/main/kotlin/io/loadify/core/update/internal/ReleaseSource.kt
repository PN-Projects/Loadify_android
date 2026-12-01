package io.loadify.core.update.internal

import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.flatMap
import io.loadify.core.model.outcomeOf
import java.io.IOException
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer

/** Reads release metadata from GitHub. Fakeable for tests. */
internal interface ReleaseSource {
    /** The latest published release, or `Ok(null)` when the repository has none yet. */
    suspend fun latest(): Outcome<LatestRelease?, AppError>

    /** A small text asset (the checksum list). */
    suspend fun text(url: String): Outcome<String, AppError>
}

/**
 * [ReleaseSource] over GitHub's REST API. Unauthenticated (no token ships in the app), cookie-less,
 * and bounded: responses larger than a few hundred KB are refused rather than buffered.
 *
 * @param repo `owner/name`.
 */
internal class GitHubReleaseSource(
    private val client: OkHttpClient,
    private val repo: String,
    private val userAgent: String,
    private val apiBase: String = GITHUB_API,
) : ReleaseSource {

    override suspend fun latest(): Outcome<LatestRelease?, AppError> {
        val fetched = fetch("$apiBase/repos/$repo/releases/latest", MAX_METADATA_BYTES, allowNotFound = true)
        return fetched.flatMap { body -> if (body == null) Outcome.Ok(null) else LatestRelease.parse(body) }
    }

    override suspend fun text(url: String): Outcome<String, AppError> =
        fetch(url, MAX_CHECKSUMS_BYTES, allowNotFound = false).flatMap { body ->
            body?.let { Outcome.Ok(it) } ?: Outcome.Err(AppError.UpdateVerifyFailed(detail = "checksum list missing"))
        }

    /** GET [url] and read at most [limit] bytes; `null` for an allowed 404. */
    private suspend fun fetch(url: String, limit: Long, allowNotFound: Boolean): Outcome<String?, AppError> =
        outcomeOf({ updateErrorOf(it) { cause, detail -> AppError.UpdateCheckFailed(cause, detail) } }) {
            val request = Request.Builder().url(url)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", API_VERSION)
                .header("User-Agent", userAgent)
                .build()
            client.newCall(request).awaitResponse().use { response ->
                when {
                    response.code == HTTP_NOT_FOUND && allowNotFound -> null

                    !response.isSuccessful -> throw HttpStatusException(response.code)

                    else -> runInterruptible {
                        val source = response.body.source()
                        // request(limit + 1) buffers at most limit + 1 bytes, so a huge body never fills memory.
                        if (source.request(limit + 1)) throw IOException("response larger than $limit bytes")
                        val buffer = Buffer()
                        source.readAll(buffer)
                        buffer.readUtf8()
                    }
                }
            }
        }

    companion object {
        const val GITHUB_API = "https://api.github.com"
        private const val API_VERSION = "2022-11-28"
        private const val HTTP_NOT_FOUND = 404
        private const val MAX_METADATA_BYTES = 512L * 1024
        private const val MAX_CHECKSUMS_BYTES = 64L * 1024
    }
}
