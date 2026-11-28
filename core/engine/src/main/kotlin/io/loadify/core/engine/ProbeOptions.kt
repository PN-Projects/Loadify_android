package io.loadify.core.engine

/**
 * Knobs for one probe attempt.
 *
 * @property allowPlaylist false adds `--no-playlist` (a video inside a playlist probes the video).
 * @property extraArgs retry-profile arguments for this attempt.
 * @property extractorArgs the user's "Advanced → extractor args" setting, appended to every attempt.
 * @property forceGeneric run yt-dlp's generic extractor over the page.
 */
data class ProbeOptions(
    val timeoutSec: Int = DEFAULT_TIMEOUT_SEC,
    val allowPlaylist: Boolean = true,
    val extraArgs: List<String> = emptyList(),
    val extractorArgs: String = "",
    val forceGeneric: Boolean = false,
) {
    companion object {
        const val DEFAULT_TIMEOUT_SEC = 45
    }
}
