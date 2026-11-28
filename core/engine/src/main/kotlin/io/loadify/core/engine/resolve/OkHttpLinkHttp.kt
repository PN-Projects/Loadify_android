package io.loadify.core.engine.resolve

import io.loadify.core.algo.url.WebUrl
import io.loadify.core.engine.internal.AppErrorMapper
import io.loadify.core.engine.internal.awaitResponse
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.flatMap
import io.loadify.core.model.map
import io.loadify.core.model.outcomeOf
import java.net.InetAddress
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * [LinkHttp] on OkHttp. The injected client must be built with redirects disabled, no cookie jar
 * and [SafeDns] (see `EngineModule`); this class walks redirects itself so every hop is checked.
 */
class OkHttpLinkHttp(
    private val client: OkHttpClient,
    private val allowPrivateLiterals: Boolean = false,
) : LinkHttp {

    private class Snapshot(
        val code: Int,
        val location: String?,
        val contentType: String?,
        val contentLength: Long?,
        val contentDisposition: String?,
    )

    override suspend fun followRedirects(url: WebUrl): Outcome<WebUrl, AppError> =
        withTimeoutOrNull(REDIRECT_BUDGET_MS) { walk(url).map { it.first } }
            ?: Outcome.Err(AppError.NoNetwork(detail = "redirect budget exceeded"))

    override suspend fun head(url: WebUrl): Outcome<HeadInfo, AppError> =
        withTimeoutOrNull(HEAD_BUDGET_MS) {
            walk(url).map { (final, snap) ->
                HeadInfo(final, snap.contentType, snap.contentLength, snap.contentDisposition)
            }
        } ?: Outcome.Err(AppError.NoNetwork(detail = "HEAD budget exceeded"))

    /** Walks at most [MAX_HOPS] redirects; every hop is re-validated. O(hops) requests. */
    private suspend fun walk(start: WebUrl): Outcome<Pair<WebUrl, Snapshot>, AppError> {
        var current = start
        repeat(MAX_HOPS + 1) {
            val next = when (val hop = hop(current)) {
                is Outcome.Err -> return hop
                is Outcome.Ok -> hop.value
            }
            // A null next URL means "final response reached".
            current = next.second ?: return Outcome.Ok(current to next.first)
        }
        return Outcome.Err(AppError.Unknown(detail = "too many redirects"))
    }

    /** One request: the response facts plus the URL to visit next (null when not redirecting). */
    private suspend fun hop(url: WebUrl): Outcome<Pair<Snapshot, WebUrl?>, AppError> {
        literalViolation(url)?.let { return Outcome.Err(it) }
        return fetch(url).map { snap ->
            val next = if (snap.code in REDIRECT_CODES) snap.location?.let { resolve(url, it) } else null
            snap to next
        }
    }

    /** HEAD first; servers that reject HEAD get a 1-byte ranged GET whose body is discarded. */
    private suspend fun fetch(url: WebUrl): Outcome<Snapshot, AppError> =
        request(url, head = true).flatMap { snap ->
            if (snap.code in HEAD_REJECTED) request(url, head = false) else Outcome.Ok(snap)
        }

    private suspend fun request(url: WebUrl, head: Boolean): Outcome<Snapshot, AppError> =
        outcomeOf(AppErrorMapper::fromThrowable) {
            val builder = Request.Builder().url(url.toUrlString()).header("User-Agent", USER_AGENT)
            val request = if (head) builder.head().build() else builder.get().header("Range", "bytes=0-0").build()
            client.newCall(request).awaitResponse().use { response -> snapshotOf(response, ranged = !head) }
        }

    private fun snapshotOf(response: Response, ranged: Boolean): Snapshot {
        // A ranged GET reports the full size in Content-Range ("bytes 0-0/12345").
        val length = if (ranged) {
            response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
        } else {
            response.header("Content-Length")?.toLongOrNull()
        }
        return Snapshot(
            code = response.code,
            location = response.header("Location"),
            contentType = response.header("Content-Type"),
            contentLength = length?.takeIf { it >= 0 },
            contentDisposition = response.header("Content-Disposition"),
        )
    }

    /** Resolves a relative Location against [base]; only http(s) targets survive. */
    private fun resolve(base: WebUrl, location: String): WebUrl? =
        base.toUrlString().toHttpUrlOrNull()?.resolve(location)?.toString()?.let(WebUrl::parse)

    /** OkHttp skips DNS for IP-literal hosts, so [SafeDns] can't see them: check them here. */
    private fun literalViolation(url: WebUrl): AppError? {
        if (allowPrivateLiterals) return null
        val host = url.host.removePrefix("[").removeSuffix("]")
        val isLiteral = IPV4_LITERAL.matches(host) || host.contains(':')
        if (!isLiteral) return null
        val address = outcomeOf({ AppError.InvalidInput(it) }) { InetAddress.getByName(host) }
        return when (address) {
            is Outcome.Err -> address.error

            is Outcome.Ok -> if (SafeDns.isNonPublic(
                    address.value,
                )
            ) {
                AppError.InvalidInput(detail = "private address")
            } else {
                null
            }
        }
    }

    private companion object {
        const val MAX_HOPS = 5
        const val REDIRECT_BUDGET_MS = 6_000L
        const val HEAD_BUDGET_MS = 8_000L
        val REDIRECT_CODES = 300..399
        val HEAD_REJECTED = setOf(403, 405, 501)
        val IPV4_LITERAL = Regex("""\d{1,3}(?:\.\d{1,3}){3}""")

        /** Generic, identity-free browser UA: some short-link services refuse empty agents. */
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
    }
}
