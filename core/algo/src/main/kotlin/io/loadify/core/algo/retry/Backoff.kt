package io.loadify.core.algo.retry

import kotlin.random.Random

/**
 * Exponential backoff with full jitter: `delay = random(0, min(cap, base·2^attempt))`.
 * A server `Retry-After` is honoured, clamped to [capMillis]. Inject [random] for deterministic tests.
 * O(1); overflow-safe for any attempt number.
 */
class Backoff(
    private val baseMillis: Long = DEFAULT_BASE_MS,
    private val capMillis: Long = DEFAULT_CAP_MS,
    val maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
    private val random: Random = Random.Default,
) {
    init {
        require(baseMillis > 0 && capMillis >= baseMillis && maxAttempts >= 0)
    }

    /**
     * Delay before retry number [attempt] (0-based), or null when attempts are exhausted.
     * @param retryAfterSec the server's `Retry-After`, if it sent one.
     */
    fun delayMillis(attempt: Int, retryAfterSec: Long? = null): Long? {
        if (attempt < 0 || attempt >= maxAttempts) return null
        if (retryAfterSec != null) return (retryAfterSec.coerceAtLeast(0) * MILLIS).coerceAtMost(capMillis)
        return random.nextLong(0, upperBound(attempt) + 1)
    }

    /** `min(cap, base·2^attempt)` without overflowing. */
    fun upperBound(attempt: Int): Long {
        val shift = attempt.coerceAtLeast(0)
        // Saturate instead of overflowing: base·2^shift is "infinite" once it exceeds Long.MAX_VALUE.
        val overflows = shift > MAX_SHIFT || baseMillis > (Long.MAX_VALUE shr shift)
        val scaled = if (overflows) Long.MAX_VALUE else baseMillis shl shift
        return minOf(capMillis, scaled)
    }

    companion object {
        const val DEFAULT_BASE_MS = 2_000L
        const val DEFAULT_CAP_MS = 60_000L
        const val DEFAULT_MAX_ATTEMPTS = 5
        private const val MILLIS = 1_000L
        private const val MAX_SHIFT = 62
    }
}
