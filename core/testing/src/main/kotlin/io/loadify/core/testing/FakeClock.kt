package io.loadify.core.testing

import io.loadify.core.model.common.Clock
import java.util.concurrent.atomic.AtomicLong

/**
 * Manually advanced [Clock]. Wall and monotonic time move together so tests can reason about
 * both with one [advanceBy] call. Thread-safe.
 */
class FakeClock(startMillis: Long = 1_700_000_000_000L) : Clock {
    private val wallMillis = AtomicLong(startMillis)
    private val monoNanos = AtomicLong(0)

    override fun nowMillis(): Long = wallMillis.get()

    override fun monotonicNanos(): Long = monoNanos.get()

    /** Moves both clocks forward by [millis] (must be non-negative). */
    fun advanceBy(millis: Long) {
        require(millis >= 0) { "time cannot go backwards: $millis" }
        wallMillis.addAndGet(millis)
        monoNanos.addAndGet(millis * NANOS_PER_MILLI)
    }

    /** Sets the wall clock only; the monotonic clock never jumps, matching real devices. */
    fun setWallMillis(millis: Long) {
        wallMillis.set(millis)
    }

    private companion object {
        const val NANOS_PER_MILLI = 1_000_000L
    }
}
