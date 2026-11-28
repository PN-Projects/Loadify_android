package io.loadify.core.algo.url

/**
 * Finds every http(s) URL in free text.
 *
 * The candidate regex is a single character class with no nested quantifiers, so matching is
 * linear (no catastrophic backtracking). Trailing punctuation and unbalanced closing brackets are
 * trimmed with one bracket-count pass per candidate. Results are de-duplicated by
 * [UrlNormalizer.canonicalKey] while keeping first-seen order.
 */
object UrlExtractor {
    private val CANDIDATE = Regex("""https?://[^\s<>"'`]+""", RegexOption.IGNORE_CASE)

    /** A whole-input bare domain such as `youtube.com/watch?v=…` (users often drop the scheme). */
    private val SCHEMELESS = Regex("""^(?:www\.)?[\p{L}\p{N}-]+(?:\.[\p{L}\p{N}-]+)*\.\p{L}{2,}(?:[/?#]\S*)?$""")

    private const val TRAILING = ".,;:!?'\"…。，、"

    /**
     * Returns the distinct URLs in [text], in order of appearance. Never throws.
     *
     * Time O(L + k log k) is the spec bound; this implementation is O(L + k) using a
     * LinkedHashMap keyed by canonical key. Space O(L).
     */
    fun extract(text: String): List<WebUrl> {
        val found = LinkedHashMap<String, WebUrl>()
        for (match in CANDIDATE.findAll(text)) {
            val url = WebUrl.parse(trimTrailing(match.value)) ?: continue
            found.putIfAbsent(UrlNormalizer.canonicalKey(url), url)
        }
        if (found.isEmpty()) schemelessFallback(text)?.let { found[UrlNormalizer.canonicalKey(it)] = it }
        return found.values.toList()
    }

    private fun schemelessFallback(text: String): WebUrl? {
        val token = text.trim()
        if (token.length > WebUrl.MAX_LENGTH || !SCHEMELESS.matches(token)) return null
        return WebUrl.parse("https://$token")
    }

    /**
     * Strips trailing punctuation and closing brackets that have no opening partner inside the
     * candidate (so `https://x.org/a_(b)` keeps its `)` but `(see https://x.org/a)` drops it).
     * O(L): bracket counts are taken once, then decremented while trimming.
     */
    internal fun trimTrailing(candidate: String): String {
        var openRound = 0
        var closeRound = 0
        var openSquare = 0
        var closeSquare = 0
        var openCurly = 0
        var closeCurly = 0
        for (c in candidate) {
            when (c) {
                '(' -> openRound++
                ')' -> closeRound++
                '[' -> openSquare++
                ']' -> closeSquare++
                '{' -> openCurly++
                '}' -> closeCurly++
            }
        }
        var end = candidate.length
        while (end > 0) {
            val c = candidate[end - 1]
            when {
                c in TRAILING -> end--

                c == ')' && closeRound > openRound -> {
                    closeRound--
                    end--
                }

                c == ']' && closeSquare > openSquare -> {
                    closeSquare--
                    end--
                }

                c == '}' && closeCurly > openCurly -> {
                    closeCurly--
                    end--
                }

                else -> break
            }
        }
        return candidate.substring(0, end)
    }
}
