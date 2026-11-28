package io.loadify.core.engine.internal

import io.loadify.core.algo.url.Redactor

/**
 * Fixed-size ring buffer of the last [capacity] log lines (≤ 40 lines in the Failure
 * sheet). O(1) per add, O(capacity) memory; text is redacted when read.
 *
 * Thread-confined: written only by the engine's single stdout reader thread, read after it ends.
 */
internal class LogTail(private val capacity: Int = DEFAULT_CAPACITY) {
    private val lines = arrayOfNulls<String>(capacity)
    private var next = 0
    private var size = 0

    fun add(line: String) {
        if (line.isBlank()) return
        lines[next] = line.take(MAX_LINE)
        next = (next + 1) % capacity
        if (size < capacity) size++
    }

    /** Oldest first, redacted. */
    fun text(extra: String? = null): String {
        val start = (next - size + capacity) % capacity
        val ordered = (0 until size).mapNotNull { lines[(start + it) % capacity] }
        val all = (ordered + extra?.lines().orEmpty().filter(String::isNotBlank)).takeLast(capacity)
        return Redactor.redactText(all.joinToString("\n"))
    }

    private companion object {
        const val DEFAULT_CAPACITY = 40
        const val MAX_LINE = 500
    }
}
