package io.loadify.core.model.media

/**
 * Audio output. [ORIGINAL] keeps the source stream without conversion.
 *
 * @property ytDlpName value for `--audio-format`, or null when no conversion runs.
 */
enum class AudioFormat(val label: String, val ytDlpName: String?, val mime: String) {
    ORIGINAL("Original", null, "audio/*"),
    M4A("M4A", "m4a", "audio/mp4"),
    MP3("MP3", "mp3", "audio/mpeg"),
    OPUS("Opus", "opus", "audio/ogg"),
}
