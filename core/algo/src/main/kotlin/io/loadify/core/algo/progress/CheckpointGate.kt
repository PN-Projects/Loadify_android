package io.loadify.core.algo.progress

/**
 * Decides when a job's progress is persisted to Room: when at least
 * [minIntervalNanos] passed, **or** progress moved by [minPercentDelta] points, **or** the stage
 * changed. Terminal transitions always write (call [force]). O(1) per call.
 */
class CheckpointGate(
    private val minIntervalNanos: Long = DEFAULT_INTERVAL_NANOS,
    private val minPercentDelta: Float = DEFAULT_PERCENT_DELTA,
) {
    private var lastNanos: Long? = null
    private var lastPercent: Float? = null
    private var lastStage: Any? = null

    /** True (and recorded) when a checkpoint should be written now. */
    fun shouldWrite(nowNanos: Long, percent: Float?, stage: Any?): Boolean {
        val last = lastNanos
        val due = last == null || nowNanos - last >= minIntervalNanos ||
            stage != lastStage ||
            (
                percent != null &&
                    (lastPercent == null || kotlin.math.abs(percent - (lastPercent ?: 0f)) >= minPercentDelta)
                )
        if (due) force(nowNanos, percent, stage)
        return due
    }

    /** Records a write that happened regardless of the gate (pause, cancel, failure, finish). */
    fun force(nowNanos: Long, percent: Float?, stage: Any?) {
        lastNanos = nowNanos
        lastPercent = percent
        lastStage = stage
    }

    companion object {
        const val DEFAULT_INTERVAL_NANOS = 2_000_000_000L
        const val DEFAULT_PERCENT_DELTA = 1f
    }
}
