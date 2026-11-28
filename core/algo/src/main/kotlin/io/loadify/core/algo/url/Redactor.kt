package io.loadify.core.algo.url

/**
 * Removes privacy-sensitive data from text before it is logged or offered in "Copy details"
 *: query values (which carry signatures, session ids and tokens) and
 * long token-like runs.
 */
object Redactor {
    private const val MASK = "…"
    private const val TOKEN_MASK = "[redacted]"
    private val URL_IN_TEXT = Regex("""https?://[^\s<>"'`]+""", RegexOption.IGNORE_CASE)

    // `=` only as trailing base64 padding, so "key=<token>" keeps its label.
    private val TOKEN_LIKE = Regex("""[A-Za-z0-9_\-+/]{32,}={0,2}""")

    /** Keeps scheme, host, path and parameter names; masks every value and drops the fragment. O(L). */
    fun redactUrl(raw: String): String {
        val url = WebUrl.parse(raw) ?: return TOKEN_MASK
        return url.copy(
            query = url.query.map { if (it.value == null) it else it.copy(value = MASK) },
            fragment = null,
        ).toUrlString()
    }

    /**
     * Redacts every URL in [text], then masks token-like runs (>= 32 chars of base64/hex
     * alphabet), then truncates to [maxLength]. O(L).
     */
    fun redactText(text: String, maxLength: Int = DEFAULT_MAX): String {
        val urlsMasked = URL_IN_TEXT.replace(text) { match ->
            val url = UrlExtractor.trimTrailing(match.value)
            // Keep the trimmed punctuation so surrounding prose stays readable.
            redactUrl(url) + match.value.substring(url.length)
        }
        val tokensMasked = TOKEN_LIKE.replace(urlsMasked, TOKEN_MASK)
        return if (tokensMasked.length <= maxLength) tokensMasked else tokensMasked.take(maxLength) + MASK
    }

    const val DEFAULT_MAX = 4_000
}
