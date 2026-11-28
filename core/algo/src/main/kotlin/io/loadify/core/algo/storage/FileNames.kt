package io.loadify.core.algo.storage

/**
 * Safe, collision-free file names.
 *
 * [sanitize] is a single pass over code points: path separators, `: * ? " < > |` and control
 * characters become `_`; whitespace runs collapse; leading/trailing dots and spaces go; Windows
 * reserved device names are defused; the base is truncated to fit [MAX_BYTES] UTF-8 bytes at a
 * code-point boundary while the extension is preserved. Idempotent. O(L).
 *
 * [unique] resolves collisions with ` (1)`, ` (2)` … against a set of existing names fetched once
 * (no repeated filesystem probing): O(k) set lookups for k collisions.
 */
object FileNames {
    const val MAX_BYTES = 150
    private const val FALLBACK = "download"
    private const val MAX_EXT_CHARS = 10
    private val FORBIDDEN = setOf('\\', '/', ':', '*', '?', '"', '<', '>', '|')
    private val RESERVED = setOf("CON", "PRN", "AUX", "NUL") +
        (1..9).map { "COM$it" } + (1..9).map { "LPT$it" }
    private const val CONTROL_LIMIT = 0x20
    private const val DEL = 0x7F
    private const val UTF8_1 = 0x80
    private const val UTF8_2 = 0x800
    private const val UTF8_3 = 0x10000
    private const val WIDTH_3 = 3
    private const val WIDTH_4 = 4

    fun sanitize(name: String, maxBytes: Int = MAX_BYTES): String {
        // Normal form = fixed point of one pass. Truncation can expose a new short "extension"
        // (e.g. "x..1"), which a second pass would split differently; iterating makes the result
        // provably idempotent. Each pass is O(L) and never lengthens the name, so this settles in
        // a couple of rounds (bounded defensively).
        var current = sanitizeOnce(name, maxBytes)
        repeat(MAX_NORMALISE_ROUNDS) {
            val next = sanitizeOnce(current, maxBytes)
            if (next == current) return current
            current = next
        }
        return current
    }

    private const val MAX_NORMALISE_ROUNDS = 8

    private fun sanitizeOnce(name: String, maxBytes: Int): String {
        val cleaned = clean(name)
        val (rawBase, ext) = splitExtension(cleaned)
        val extPart = if (ext.isEmpty()) "" else ".$ext"
        val budget = (maxBytes - utf8Length(extPart)).coerceAtLeast(1)
        var base = truncateUtf8(rawBase, budget).trim(' ', '.')
        if (base.isEmpty()) base = FALLBACK
        if (base.uppercase() in RESERVED) base = "_$base"
        return base + extPart
    }

    /** First of `desired`, `base (1).ext`, `base (2).ext`, … not in [existing]. */
    fun unique(desired: String, existing: Set<String>, maxBytes: Int = MAX_BYTES): String =
        unique(desired, maxBytes) { it in existing }

    /**
     * First of `desired`, `base (1).ext`, … for which [isTaken] is false; candidates stay within
     * [maxBytes]. The predicate lets case-insensitive targets compare folded names while the
     * result keeps the original casing. O(k) predicate calls for k collisions.
     */
    fun unique(desired: String, maxBytes: Int = MAX_BYTES, isTaken: (String) -> Boolean): String {
        if (!isTaken(desired)) return desired
        val (base, ext) = splitExtension(desired)
        val extPart = if (ext.isEmpty()) "" else ".$ext"
        var k = 1
        while (true) {
            val suffix = " ($k)"
            val room = (maxBytes - utf8Length(extPart) - utf8Length(suffix)).coerceAtLeast(1)
            val candidate = truncateUtf8(base, room).trimEnd(' ', '.').ifEmpty { FALLBACK } + suffix + extPart
            if (!isTaken(candidate)) return candidate
            k++
        }
    }

    /** Replaces forbidden/control characters, collapses whitespace, trims dots/spaces. */
    private fun clean(name: String): String {
        val out = StringBuilder(name.length)
        var lastWasSpace = false
        var i = 0
        while (i < name.length) {
            val cp = name.codePointAt(i)
            i += Character.charCount(cp)
            when {
                Character.isWhitespace(cp) || Character.isSpaceChar(cp) -> {
                    if (!lastWasSpace) out.append(' ')
                    lastWasSpace = true
                }

                cp < CONTROL_LIMIT || cp == DEL || (cp < Char.MAX_VALUE.code && cp.toChar() in FORBIDDEN) -> {
                    out.append('_')
                    lastWasSpace = false
                }

                else -> {
                    out.appendCodePoint(cp)
                    lastWasSpace = false
                }
            }
        }
        return out.toString().trim(' ', '.')
    }

    /** Extension = short alphanumeric suffix after the last dot (not a leading dot). */
    internal fun splitExtension(name: String): Pair<String, String> {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return name to ""
        val ext = name.substring(dot + 1)
        val valid = ext.length <= MAX_EXT_CHARS && ext.all { it.isLetterOrDigit() && it.code < DEL }
        return if (valid) name.substring(0, dot) to ext else name to ""
    }

    internal fun utf8Length(s: String): Int {
        var bytes = 0
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            i += Character.charCount(cp)
            bytes += utf8Width(cp)
        }
        return bytes
    }

    /** Longest prefix of [s] whose UTF-8 encoding fits [maxBytes]; never splits a code point. */
    internal fun truncateUtf8(s: String, maxBytes: Int): String {
        var bytes = 0
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val w = utf8Width(cp)
            if (bytes + w > maxBytes) break
            bytes += w
            i += Character.charCount(cp)
        }
        return s.substring(0, i)
    }

    private fun utf8Width(cp: Int): Int = when {
        cp < UTF8_1 -> 1
        cp < UTF8_2 -> 2
        cp < UTF8_3 -> WIDTH_3
        else -> WIDTH_4
    }
}
