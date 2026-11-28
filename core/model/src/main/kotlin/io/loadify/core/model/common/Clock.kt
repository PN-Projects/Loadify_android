package io.loadify.core.model.common

/**
 * Injected time source so TTLs, backoff, ETA and timestamps are deterministic in tests.
 */
interface Clock {
    /** Wall-clock epoch milliseconds (UTC); used for persisted timestamps. */
    fun nowMillis(): Long

    /** Monotonic nanoseconds; used for durations (speed, throttling) because it never jumps. */
    fun monotonicNanos(): Long
}

/** Production [Clock] backed by the JVM. */
object SystemWallClock : Clock {
    override fun nowMillis(): Long = System.currentTimeMillis()

    override fun monotonicNanos(): Long = System.nanoTime()
}
