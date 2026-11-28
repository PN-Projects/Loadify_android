package io.loadify.core.model.media

/**
 * Metadata for a single downloadable item.
 *
 * @property thumbnailUrl preferred thumbnail (largest at most 1280 px wide).
 * @property directPlayableUrl a stream URL the system player can open for preview, if any.
 * @property subtitles manual subtitles keyed by language code.
 * @property automaticCaptions auto-generated captions keyed by language code.
 */
data class MediaInfo(
    val id: String,
    val title: String,
    val uploader: String?,
    val durationSec: Long?,
    val thumbnailUrl: String?,
    val isLive: Boolean,
    val formats: List<RawFormat>,
    val subtitles: Map<String, SubtitleTrack>,
    val automaticCaptions: Map<String, SubtitleTrack>,
    val extractor: String?,
    val webpageUrl: String,
    val directPlayableUrl: String? = null,
)
