package io.loadify.core.algo.media

import io.loadify.core.model.media.AudioFormat
import io.loadify.core.model.media.MediaKind

/**
 * One selectable row on the Options screen.
 *
 * @property key stable identity for selection state and list keys.
 * @property label "1080p", "M4A", …
 * @property container display container, e.g. "MP4".
 * @property badge "4K" / "FHD" / "HD" / "SD" or null.
 * @property sizeBytes best size estimate for the whole download (video + paired audio), or null.
 * @property isEstimate true when [sizeBytes] is derived (approximate size or bitrate × duration).
 * @property detail codec · fps · bitrate line for "More formats".
 * @property audioFormat target audio format for audio rows.
 */
data class QualityOption(
    val key: String,
    val kind: MediaKind,
    val label: String,
    val height: Int?,
    val fps: Int?,
    val container: String,
    val badge: String?,
    val videoFormatId: String?,
    val audioFormatId: String?,
    val sizeBytes: Long?,
    val isEstimate: Boolean,
    val detail: String,
    val audioFormat: AudioFormat? = null,
)
