package io.loadify.core.algo.url

/**
 * The result of applying [HostRules] to a URL.
 *
 * @property probeUrl what to hand to yt-dlp. The original URL is kept separately for history.
 * @property playlistUrl set for "video inside a playlist" links so the UI can offer
 *   "Open playlist instead".
 * @property preferAudio the source is audio-first (e.g. YouTube Music), so Options opens on Audio.
 */
data class LinkTarget(
    val probeUrl: WebUrl,
    val kind: LinkKind,
    val playlistUrl: WebUrl? = null,
    val preferAudio: Boolean = false,
)
