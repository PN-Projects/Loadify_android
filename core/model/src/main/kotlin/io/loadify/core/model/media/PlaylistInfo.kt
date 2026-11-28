package io.loadify.core.model.media

/** A playlist, channel, carousel or multi-embed page. */
data class PlaylistInfo(
    val id: String,
    val title: String,
    val uploader: String?,
    val webpageUrl: String,
    val entries: List<PlaylistEntry>,
)
