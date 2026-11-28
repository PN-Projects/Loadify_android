package io.loadify.core.model.media

/**
 * Default quality setting. [maxHeight] bounds the preset selector; `null` means
 * "best available". [AUDIO_ONLY] makes audio the default tab.
 */
enum class QualityPreset(val label: String, val maxHeight: Int?) {
    BEST("Best", null),
    P2160("2160p", 2160),
    P1440("1440p", 1440),
    P1080("1080p", 1080),
    P720("720p", 720),
    P480("480p", 480),
    P360("360p", 360),
    AUDIO_ONLY("Audio only", null),
}
