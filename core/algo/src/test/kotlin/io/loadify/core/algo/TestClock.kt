package io.loadify.core.algo

import io.loadify.core.model.common.Clock

/** Minimal manual clock for pure-JVM tests (`:core:testing` is an Android module). */
class TestClock(var millis: Long = 0) : Clock {
    override fun nowMillis(): Long = millis

    override fun monotonicNanos(): Long = millis * 1_000_000
}
