package io.loadify.core.model.media

/**
 * What a probe found.
 *
 * @property sourceUrl the URL the user gave (kept for history).
 * @property probeUrl the normalised URL yt-dlp was given; downloads use it.
 * @property resolvedVia which resolver attempt succeeded, for the debug log.
 * @property engineArgs extra engine arguments of the attempt that succeeded (retry profile or
 *   generic-extractor flag); downloads reuse them so they take the same path that worked.
 */
sealed interface ProbeResult {
    val sourceUrl: String
    val probeUrl: String
    val resolvedVia: String
    val engineArgs: List<String>

    /**
     * One item.
     *
     * @property playlistUrl set when the URL was a video inside a playlist (`watch?v=ID&list=L`),
     *   so the UI can offer "Open playlist instead".
     * @property preferAudio the source is audio-first (YouTube Music, SoundCloud): Options opens on Audio.
     */
    data class Single(
        val info: MediaInfo,
        override val sourceUrl: String,
        override val probeUrl: String,
        override val resolvedVia: String,
        override val engineArgs: List<String> = emptyList(),
        val playlistUrl: String? = null,
        val preferAudio: Boolean = false,
    ) : ProbeResult

    /** Several items; leads to the playlist picker. */
    data class Playlist(
        val info: PlaylistInfo,
        override val sourceUrl: String,
        override val probeUrl: String,
        override val resolvedVia: String,
        override val engineArgs: List<String> = emptyList(),
    ) : ProbeResult
}
