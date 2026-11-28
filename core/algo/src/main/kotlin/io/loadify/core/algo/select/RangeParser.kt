package io.loadify.core.algo.select

import java.util.BitSet

/**
 * Playlist range syntax: `token := N | N-M | N- | -M`, comma/space separated,
 * 1-based (e.g. `1-5, 8, 10-12`).
 *
 * Tokens are parsed to intervals clamped to `[1, n]`, sorted and merged in one pass
 * (O(k log k)), then materialised word-wise into a [BitSet] (O(n/64)). Invalid tokens are
 * reported with their character span so the field can highlight them.
 */
object RangeParser {

    /** @property start inclusive char offset, @property end exclusive. */
    data class TokenError(val token: String, val start: Int, val end: Int)

    data class Result(val selection: BitSet, val errors: List<TokenError>) {
        val count: Int get() = selection.cardinality()
    }

    private val TOKEN = Regex("""[^,\s]+""")
    private val SHAPE = Regex("""(?<from>\d*)-(?<to>\d*)|(?<single>\d+)""")

    fun parse(text: String, n: Int): Result {
        val errors = ArrayList<TokenError>()
        val intervals = ArrayList<IntArray>()
        for (match in TOKEN.findAll(text)) {
            val interval = toInterval(match.value, n)
            if (interval == null) {
                errors += TokenError(match.value, match.range.first, match.range.last + 1)
            } else {
                intervals += interval
            }
        }
        val selection = BitSet(n)
        for (merged in merge(intervals)) selection.set(merged[0] - 1, merged[1])
        return Result(selection, errors)
    }

    /** Null for malformed or entirely out-of-range tokens. Values are clamped to [1, n]. */
    private fun toInterval(token: String, n: Int): IntArray? {
        // A bare "-" matches the shape but names no position.
        val m = SHAPE.matchEntire(token)?.takeIf { it.value != "-" } ?: return null
        val single = m.groups["single"]?.value
        val from = (single ?: m.groups["from"]?.value.orEmpty()).ifEmpty { "1" }.toLongOrNull()
        val to = (single ?: m.groups["to"]?.value.orEmpty()).ifEmpty { "$n" }.toLongOrNull()
        val hi = to?.let { minOf(it, n.toLong()) }
        // Overflowing numbers, reversed and entirely out-of-range intervals are invalid.
        return if (from != null && hi != null && from in 1..hi) intArrayOf(from.toInt(), hi.toInt()) else null
    }

    /**
     * Inverse of [parse]: the shortest canonical text for [selection] ("1-5,8,10-12"), so a
     * selection can travel as a compact navigation argument. One pass over the set bits using
     * `nextSetBit` / `nextClearBit`: O(n/64 + runs). `parse(format(s), n)` returns `s` again.
     */
    fun format(selection: BitSet): String = buildString {
        var start = selection.nextSetBit(0)
        while (start >= 0) {
            val end = selection.nextClearBit(start) // exclusive
            if (isNotEmpty()) append(',')
            append(start + 1)
            if (end - start > 1) append('-').append(end)
            start = selection.nextSetBit(end)
        }
    }

    /** Sort by start, merge overlapping or adjacent intervals. O(k log k). */
    internal fun merge(intervals: List<IntArray>): List<IntArray> {
        if (intervals.isEmpty()) return emptyList()
        val sorted = intervals.sortedBy { it[0] }
        val out = ArrayList<IntArray>()
        var current = sorted[0].copyOf()
        for (i in 1 until sorted.size) {
            val next = sorted[i]
            if (next[0] <= current[1] + 1) {
                current[1] = maxOf(current[1], next[1])
            } else {
                out += current
                current = next.copyOf()
            }
        }
        out += current
        return out
    }
}
