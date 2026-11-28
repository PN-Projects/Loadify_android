package io.loadify.core.algo.media

import io.loadify.core.model.media.QualityPreset

/**
 * Size estimates for items whose formats are not known yet (flat playlist entries; fitting a
 * playlist into free space needs sizes). Duration × a typical total bitrate for the
 * preset. These are heuristics, not measurements: callers always present them with "~".
 *
 * Bitrates are rough averages for H.264/VP9 video plus ~128 kbps AAC/Opus audio as served by large
 * video sites; real files vary widely (static slides are far smaller, high-motion 60 fps larger).
 */
object PresetEstimate {
    private const val BITS_PER_BYTE = 8
    private const val KBIT = 1000L
    private const val KBPS_BEST = 8_000
    private const val KBPS_P2160 = 16_000
    private const val KBPS_P1440 = 9_000
    private const val KBPS_P1080 = 4_500
    private const val KBPS_P720 = 2_500
    private const val KBPS_P480 = 1_200
    private const val KBPS_P360 = 800
    private const val KBPS_AUDIO_ONLY = 160

    /** Total kbps per preset (video + audio). */
    fun kbps(preset: QualityPreset): Int = when (preset) {
        QualityPreset.BEST -> KBPS_BEST
        QualityPreset.P2160 -> KBPS_P2160
        QualityPreset.P1440 -> KBPS_P1440
        QualityPreset.P1080 -> KBPS_P1080
        QualityPreset.P720 -> KBPS_P720
        QualityPreset.P480 -> KBPS_P480
        QualityPreset.P360 -> KBPS_P360
        QualityPreset.AUDIO_ONLY -> KBPS_AUDIO_ONLY
    }

    /** Estimated bytes for [durationSec] at [preset], or null when the duration is unknown. O(1). */
    fun bytes(durationSec: Long?, preset: QualityPreset): Long? {
        val seconds = durationSec?.takeIf { it > 0 } ?: return null
        return seconds * kbps(preset) * KBIT / BITS_PER_BYTE
    }
}
