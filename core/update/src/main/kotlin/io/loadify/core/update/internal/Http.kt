package io.loadify.core.update.internal

import io.loadify.core.algo.url.GitHubHosts
import io.loadify.core.model.AppError
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import javax.inject.Qualifier
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Interceptor
import okhttp3.Response

/** OkHttp client for app updates: cookie-less, HTTPS to GitHub release hosts only. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class UpdateHttp

/**
 * Network allow-list: every hop, including redirects to the asset CDN, must be HTTPS on GitHub's
 * release hosts. Anything else aborts the request before a byte is sent.
 */
internal class ReleaseHostInterceptor(
    private val isAllowed: (String) -> Boolean = GitHubHosts::isReleaseHost,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val url = chain.request().url
        if (!url.isHttps || !isAllowed(url.host)) throw BlockedHostException(url.host)
        return chain.proceed(chain.request())
    }
}

internal class BlockedHostException(host: String) : IOException("Blocked update host: $host")

/** HTTP status the updater could not use; [code] decides the error. */
internal class HttpStatusException(val code: Int) : IOException("HTTP $code")

/**
 * Suspends until [Call] has a response without blocking a thread. Cancelling the coroutine
 * cancels the call; a response that arrives after cancellation is closed so nothing leaks.
 */
internal suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(
        object : Callback {
            override fun onResponse(call: Call, response: Response) {
                cont.resume(response) { _, value, _ -> value.close() }
            }

            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }
        },
    )
}

/**
 * Maps a failure while talking to GitHub to the error the person sees. Connectivity problems are
 * [AppError.NoNetwork] (the cause is known and fixable); everything else uses [orElse].
 */
internal fun updateErrorOf(e: Throwable, orElse: (Throwable, String) -> AppError): AppError = when (e) {
    is UnknownHostException, is ConnectException, is NoRouteToHostException ->
        AppError.NoNetwork(cause = e, detail = e.javaClass.simpleName)

    is InterruptedIOException -> AppError.NoNetwork(cause = e, detail = "timed out")

    is HttpStatusException -> orElse(e, statusDetail(e.code))

    else -> orElse(e, e.message?.take(MAX_DETAIL) ?: e.javaClass.simpleName)
}

private fun statusDetail(code: Int): String = when (code) {
    // GitHub allows 60 unauthenticated API calls an hour per IP; shared networks can run out.
    HTTP_FORBIDDEN, HTTP_TOO_MANY_REQUESTS -> "GitHub rate limit reached (HTTP $code)"

    else -> "HTTP $code"
}

private const val MAX_DETAIL = 200
private const val HTTP_FORBIDDEN = 403
private const val HTTP_TOO_MANY_REQUESTS = 429
