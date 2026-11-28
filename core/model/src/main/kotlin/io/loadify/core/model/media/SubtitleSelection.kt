package io.loadify.core.model.media

import kotlinx.serialization.Serializable

/**
 * Subtitle add-on for a download.
 *
 * @property embed true embeds into the container; false writes a separate file.
 */
@Serializable
data class SubtitleSelection(
    val languages: List<String>,
    val includeAutomatic: Boolean,
    val embed: Boolean,
)
