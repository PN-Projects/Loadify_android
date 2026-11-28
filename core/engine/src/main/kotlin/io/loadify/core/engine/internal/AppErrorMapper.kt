package io.loadify.core.engine.internal

import io.loadify.core.algo.url.Redactor
import io.loadify.core.model.AppError
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Maps engine failures to typed [AppError]s: exception type first, then an ordered
 * `(pattern, factory)` table over yt-dlp's `ERROR:` lines; first match wins.
 *
 * Order matters: specific, definitive causes (login, DRM, geo, removed) are checked before
 * transport-level ones so "HTTP Error 403: … Sign in to confirm" maps to LOGIN_REQUIRED.
 * Matching is O(R·L) for R rules over the error text of length L (R is a small constant).
 */
internal object AppErrorMapper {
    private const val MAX_DETAIL = 300

    private class Rule(val pattern: Regex, val build: (detail: String, cause: Throwable?) -> AppError)

    private fun rule(pattern: String, build: (String, Throwable?) -> AppError) =
        Rule(Regex(pattern, RegexOption.IGNORE_CASE), build)

    private val RULES: List<Rule> = listOf(
        rule("""not a bot|confirm you.?re not a robot""") { d, c ->
            AppError.LoginRequired(isBotCheck = true, cause = c, detail = d)
        },
        rule("""no video in this post|there is no video|only (?:has )?(?:images|photos)""") { d, c ->
            AppError.PhotoOnly(cause = c, detail = d)
        },
        rule("""\bDRM\b""") { d, c -> AppError.Drm(cause = c, detail = d) },
        rule(
            """login required|\blog ?in\b|\bsign in\b|members[- ]only|private video|this video is private|""" +
                """private account|confirm your age|age[- ]restricted|use --cookies|--cookies-from-browser|""" +
                """requires authentication|account is required""",
        ) { d, c -> AppError.LoginRequired(cause = c, detail = d) },
        rule("""available in your (?:country|location|region)|geo[- ]?restrict|geo[- ]?block|blocked in your""") {
                d,
                c,
            ->
            AppError.GeoBlocked(cause = c, detail = d)
        },
        rule("""is live|live event will begin|premieres? in|is_live""") { d, c ->
            AppError.LiveUnsupported(cause = c, detail = d)
        },
        rule(
            """video unavailable|has been removed|does not exist|no longer available|HTTP Error 404|HTTP Error 410""",
        ) { d, c ->
            AppError.Unavailable(cause = c, detail = d)
        },
        rule("""HTTP Error 429|too many requests|rate[- ]limit""") { d, c ->
            AppError.RateLimited(cause = c, detail = d)
        },
        rule("""Requested format is not available""") { d, c -> AppError.FormatUnavailable(cause = c, detail = d) },
        rule("""No video formats found|no formats found""") { d, c -> AppError.NoFormats(cause = c, detail = d) },
        rule("""HTTP Error 403|Forbidden|page needs to be reloaded""") { d, c ->
            AppError.Forbidden(cause = c, detail = d)
        },
        rule("""No space left|ENOSPC|disk full""") { d, c -> AppError.NoSpace(cause = c, detail = d) },
        rule("""Postprocessing|ffmpeg|ffprobe|Conversion failed|\[Merger\]|Embedding|EmbedThumbnail""") { d, c ->
            AppError.PostprocessFailed(cause = c, detail = d)
        },
        // A site cutting the body short (seen consistently from Instagram without login) is a
        // refusal, not a dead connection: "No connection" would mislead the user.
        rule("""IncompleteRead""") { d, c -> AppError.Forbidden(cause = c, detail = d) },
        rule(
            """Unable to resolve host|Network is unreachable|timed out|Connection reset|Name or service not known|""" +
                """Temporary failure in name resolution|Connection refused|getaddrinfo failed|""" +
                """No address associated|Remote end closed|EOF occurred|SSLError|""" +
                """record layer failure|RemoteDisconnected|ConnectionResetError|Read timed out""",
        ) { d, c -> AppError.NoNetwork(cause = c, detail = d) },
        rule("""Unsupported URL|no suitable extractor""") { d, c -> AppError.UnsupportedUrl(cause = c, detail = d) },
        rule(
            """please report this issue|KeyError|TypeError|IndexError|AttributeError|""" +
                """ExtractorError|Unable to extract""",
        ) { d, c ->
            AppError.ExtractorBroken(cause = c, detail = d)
        },
    )

    /** Maps raw engine error text (stderr). Never throws. */
    fun fromEngineText(text: String?, cause: Throwable? = null): AppError {
        val focus = focusLines(text.orEmpty())
        val detail = Redactor.redactText(focus, MAX_DETAIL)
        val match = RULES.firstOrNull { it.pattern.containsMatchIn(focus) }
        // The cause (e.g. YoutubeDLException carrying full stderr) is always preserved.
        return match?.build?.invoke(detail, cause) ?: AppError.Unknown(cause, detail.ifEmpty { null })
    }

    /** Maps a thrown exception from the adapter boundary. Never throws. */
    fun fromThrowable(t: Throwable): AppError = when (t) {
        is UnknownHostException, is ConnectException, is NoRouteToHostException, is SocketTimeoutException ->
            AppError.NoNetwork(t, Redactor.redactText(t.message.orEmpty(), MAX_DETAIL))

        is SSLException -> AppError.NoNetwork(t, Redactor.redactText(t.message.orEmpty(), MAX_DETAIL))

        is SecurityException -> AppError.DestInvalid(t, t.javaClass.simpleName)

        is InterruptedIOException, is SocketException -> AppError.NoNetwork(t, t.javaClass.simpleName)

        is IOException -> fromEngineText(t.message, t)

        else -> fromEngineText(t.message, t)
    }

    /**
     * yt-dlp prefixes fatal problems with `ERROR:`; matching only those lines avoids false hits on
     * informational output (e.g. a title containing "live"). Falls back to the last lines.
     */
    private fun focusLines(text: String): String {
        val lines = text.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        val errors = lines.filter { it.startsWith("ERROR:") }
        return (errors.ifEmpty { lines.takeLast(FALLBACK_LINES) }).joinToString("\n")
    }

    private const val FALLBACK_LINES = 3
}
