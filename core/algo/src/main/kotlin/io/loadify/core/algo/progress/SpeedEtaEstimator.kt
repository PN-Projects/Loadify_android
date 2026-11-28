package io.loadify.core.algo.progress

import kotlin.math.exp

/**
 * Smoothed speed and a flicker-free ETA.
 *
 * - Speed: time-weighted exponential moving average, `s' = α·x + (1−α)·s` with
 *   `α = 1 − e^(−Δt/τ)`. Each sample counts in proportion to the time it covers, so the result is
 *   independent of how often progress lines arrive. A per-sample α overstated speed under a rate
 *   limit: yt-dlp downloads in bursts, printing many lines per burst and none while it sleeps,
 *   so burst speed dominated (found in emulator testing). Samples closer than [minIntervalSec]
 *   are merged first, so a few bytes over a few microseconds never become a huge "speed".
 * - ETA: from a fixed ring buffer of the last [window] `(time, bytes)` samples:
 *   `speed = Δbytes / Δt` over the window, `eta = remaining / speed`; hidden when that speed is
 *   below [minSpeedBytesPerSec] or the total is unknown.
 *
 * O(1) time and O(window) space per sample; never produces NaN or Infinity. Byte counts going
 * backwards (a restarted stream) reset the estimator instead of producing negative speeds.
 * Not thread-safe: one estimator per job, fed by one collector.
 */
class SpeedEtaEstimator(
    private val tauSec: Double = DEFAULT_TAU_SEC,
    private val window: Int = DEFAULT_WINDOW,
    private val minSpeedBytesPerSec: Double = MIN_SPEED,
    private val minIntervalSec: Double = MIN_INTERVAL_SEC,
) {
    data class Estimate(val speedBytesPerSec: Double?, val etaSec: Long?)

    private val times = LongArray(window)
    private val bytes = LongArray(window)
    private var head = 0
    private var size = 0
    private var ema: Double? = null
    private var anchorNanos = 0L
    private var anchorBytes = 0L

    init {
        require(tauSec > 0 && window >= 2 && minIntervalSec >= 0)
    }

    fun sample(nowNanos: Long, downloadedBytes: Long, totalBytes: Long?): Estimate {
        val lastIndex = (head - 1 + window) % window
        if (size > 0 && (downloadedBytes < bytes[lastIndex] || nowNanos < times[lastIndex])) reset()
        if (size == 0) {
            anchorNanos = nowNanos
            anchorBytes = downloadedBytes
        } else {
            val dt = (nowNanos - anchorNanos) / NANOS_PER_SEC
            if (dt >= minIntervalSec && dt > 0) {
                val instant = (downloadedBytes - anchorBytes) / dt
                val weight = 1 - exp(-dt / tauSec)
                ema = ema?.let { weight * instant + (1 - weight) * it } ?: instant
                anchorNanos = nowNanos
                anchorBytes = downloadedBytes
            }
        }
        times[head] = nowNanos
        bytes[head] = downloadedBytes
        head = (head + 1) % window
        if (size < window) size++
        return Estimate(ema, eta(totalBytes, downloadedBytes))
    }

    fun reset() {
        head = 0
        size = 0
        ema = null
    }

    private fun eta(total: Long?, downloaded: Long): Long? {
        if (total == null || size < 2) return null
        val newest = (head - 1 + window) % window
        val oldest = (head - size + window) % window
        val dt = (times[newest] - times[oldest]) / NANOS_PER_SEC
        if (dt <= 0) return null
        val windowSpeed = (bytes[newest] - bytes[oldest]) / dt
        if (windowSpeed < minSpeedBytesPerSec) return null
        val remaining = (total - downloaded).coerceAtLeast(0)
        return kotlin.math.ceil(remaining / windowSpeed).toLong()
    }

    companion object {
        const val DEFAULT_TAU_SEC = 3.0
        const val MIN_INTERVAL_SEC = 0.25
        const val DEFAULT_WINDOW = 8
        const val MIN_SPEED = 1024.0
        private const val NANOS_PER_SEC = 1_000_000_000.0
    }
}
