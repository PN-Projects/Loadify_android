package io.loadify.core.model.media

import kotlinx.serialization.Serializable

/** A subtitle language offered by the site. [automatic] marks auto-generated captions. */
@Serializable
data class SubtitleTrack(
    val language: String,
    val name: String?,
    val automatic: Boolean,
    val formats: List<String>,
)
