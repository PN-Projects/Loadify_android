package io.loadify.core.model.media

import kotlinx.serialization.Serializable

/**
 * One format as reported by yt-dlp (`formats[]` in `-J` output), reduced to the fields the
 * quality ladder needs. Nullable fields are genuinely optional upstream.
 *
 * @property tbr total bitrate in kbit/s.
 * @property abr audio bitrate in kbit/s.
 */
@Serializable
data class RawFormat(
    val id: String,
    val ext: String,
    val vcodec: String? = null,
    val acodec: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val fps: Double? = null,
    val tbr: Double? = null,
    val abr: Double? = null,
    val filesize: Long? = null,
    val filesizeApprox: Long? = null,
    val protocol: String? = null,
    val formatNote: String? = null,
) {
    /** True when yt-dlp reports no video stream (`vcodec == "none"`) but an audio one. */
    val isAudioOnly: Boolean get() = vcodec == NONE && acodec != null && acodec != NONE

    /** True when yt-dlp reports no audio stream (`acodec == "none"`) but a video one. */
    val isVideoOnly: Boolean get() = acodec == NONE && vcodec != null && vcodec != NONE

    private companion object {
        const val NONE = "none"
    }
}
