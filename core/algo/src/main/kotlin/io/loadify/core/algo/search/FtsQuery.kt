package io.loadify.core.algo.search

/**
 * Turns free text into a safe FTS4 prefix query: letters/digits tokens,
 * each suffixed with `*` (`"lens bends"` → `"lens* bends*"`). Everything else, including FTS
 * operators and quotes, is dropped, so user input can never form an FTS syntax error or operator.
 * O(L).
 */
object FtsQuery {
    private const val MAX_TOKENS = 8
    private const val MAX_TOKEN_CHARS = 64

    /** Null when nothing searchable remains (the caller then skips the FTS join). */
    fun build(input: String): String? {
        val tokens = ArrayList<String>()
        val current = StringBuilder()
        fun flush() {
            if (current.isNotEmpty() && tokens.size < MAX_TOKENS) tokens += current.toString().take(MAX_TOKEN_CHARS)
            current.setLength(0)
        }
        var i = 0
        while (i < input.length) {
            val cp = input.codePointAt(i)
            i += Character.charCount(cp)
            if (Character.isLetterOrDigit(cp)) current.appendCodePoint(Character.toLowerCase(cp)) else flush()
        }
        flush()
        return if (tokens.isEmpty()) null else tokens.joinToString(" ") { "$it*" }
    }
}
