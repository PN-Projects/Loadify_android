package io.loadify.core.algo.media

import io.loadify.core.model.media.RawFormat

/** A byte count and whether it is exact. */
data class SizeEstimate(val bytes: Long, val isEstimate: Boolean) {
    operator fun plus(other: SizeEstimate): SizeEstimate =
        SizeEstimate(bytes + other.bytes, isEstimate || other.isEstimate)

    companion object {
        /** kbit/s → bytes/s. */
        private const val KBPS_TO_BYTES = 125.0

        /**
         * Size: `filesize ?: filesize_approx ?: tbr × 125 × duration`. O(1).
         * Null when nothing is known.
         */
        fun of(format: RawFormat, durationSec: Long?): SizeEstimate? {
            val exact = format.filesize
            val approx = format.filesizeApprox
            return when {
                exact != null -> SizeEstimate(exact, isEstimate = false)
                approx != null -> SizeEstimate(approx, isEstimate = true)
                else -> fromBitrate(format.tbr ?: format.abr, durationSec)
            }
        }

        /** Size of [kbps] for [durationSec], or null if either is unknown. O(1). */
        fun fromBitrate(kbps: Double?, durationSec: Long?): SizeEstimate? {
            val rate = kbps?.takeIf { it > 0 } ?: return null
            val seconds = durationSec?.takeIf { it > 0 } ?: return null
            return SizeEstimate((rate * KBPS_TO_BYTES * seconds).toLong(), isEstimate = true)
        }
    }
}
