package io.loadify.core.algo.progress

import java.util.Locale

/**
 * Display rounding: sizes "148 MB", speed one decimal "8.4 MB/s",
 * ETA "m:ss" under an hour and "h:mm:ss" above. Pure and locale-stable (decimal point),
 * matching the reference screens. O(1).
 */
object Formatters {
    private const val KB = 1000.0
    private val UNITS = arrayOf("B", "KB", "MB", "GB", "TB")
    private const val SECONDS_PER_MINUTE = 60
    private const val SECONDS_PER_HOUR = 3600
    private const val ONE_DECIMAL_BELOW = 10.0

    /** "148 MB", "1.4 GB", "512 KB". Decimal (SI) units, as file managers show. */
    fun bytes(count: Long): String {
        if (count < KB) return "${count.coerceAtLeast(0)} B"
        var value = count.toDouble()
        var unit = 0
        while (value >= KB && unit < UNITS.lastIndex) {
            value /= KB
            unit++
        }
        val text = if (value <
            ONE_DECIMAL_BELOW
        ) {
            String.format(Locale.ROOT, "%.1f", value)
        } else {
            value.toLong().toString()
        }
        return "$text ${UNITS[unit]}"
    }

    /** "8.4 MB/s" (always one decimal for the reference style). */
    fun speed(bytesPerSec: Double): String {
        val safe = if (bytesPerSec.isFinite() && bytesPerSec > 0) bytesPerSec else 0.0
        var value = safe
        var unit = 0
        while (value >= KB && unit < UNITS.lastIndex) {
            value /= KB
            unit++
        }
        return String.format(Locale.ROOT, "%.1f %s/s", value, UNITS[unit])
    }

    /** "0:11", "12:48", "1:02:03". */
    fun duration(totalSeconds: Long): String {
        val s = totalSeconds.coerceAtLeast(0)
        val hours = s / SECONDS_PER_HOUR
        val minutes = (s % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
        val seconds = s % SECONDS_PER_MINUTE
        return if (hours > 0) {
            String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
        }
    }
}
