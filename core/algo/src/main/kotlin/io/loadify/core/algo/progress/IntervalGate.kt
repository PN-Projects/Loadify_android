package io.loadify.core.algo.progress

/**
 * Lets an action through at most once per [intervalNanos] (notification updates ≤ 1 Hz). O(1). Not thread-safe.
 */
class IntervalGate(private val intervalNanos: Long) {
    private var last: Long? = null

    fun tryPass(nowNanos: Long): Boolean {
        val previous = last
        if (previous != null && nowNanos - previous < intervalNanos) return false
        last = nowNanos
        return true
    }
}
