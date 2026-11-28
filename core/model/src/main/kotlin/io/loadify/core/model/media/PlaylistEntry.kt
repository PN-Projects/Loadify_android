package io.loadify.core.model.media

/**
 * A shallow playlist entry from `--flat-playlist`. Formats are resolved at download
 * time using the chosen preset.
 *
 * @property index 1-based position, as used by the range syntax.
 * @property sizeEstimateBytes estimated size when derivable (duration x preset bitrate), else null.
 * @property requiresPlaylistIndex the item has no URL of its own (e.g. an Instagram carousel
 *   slide); it is downloaded from the playlist [url] with `--playlist-items index`.
 */
data class PlaylistEntry(
    val index: Int,
    val id: String,
    val title: String,
    val url: String,
    val durationSec: Long?,
    val thumbnailUrl: String?,
    val sizeEstimateBytes: Long? = null,
    val requiresPlaylistIndex: Boolean = false,
)
