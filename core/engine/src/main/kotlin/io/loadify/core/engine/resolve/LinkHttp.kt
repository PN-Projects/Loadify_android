package io.loadify.core.engine.resolve

import io.loadify.core.algo.url.WebUrl
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome

/** Response facts from a HEAD (or ranged GET) request used for direct-media detection. */
data class HeadInfo(
    val finalUrl: WebUrl,
    val contentType: String?,
    val contentLength: Long?,
    val contentDisposition: String?,
)

/**
 * The resolver's only direct HTTP access. Implementations must send no cookies,
 * never follow redirects to non-http(s) schemes or private/loopback addresses, and honour
 * coroutine cancellation.
 */
interface LinkHttp {
    /** Follows up to 5 redirects within 6 s; returns the final URL. */
    suspend fun followRedirects(url: WebUrl): Outcome<WebUrl, AppError>

    /** HEAD (falling back to a 1-byte ranged GET) within 8 s, following redirects. */
    suspend fun head(url: WebUrl): Outcome<HeadInfo, AppError>
}
