package io.loadify.core.model.media

import kotlinx.serialization.Serializable

/**
 * Everything the Options screen decided, persisted as `selection_json` and turned
 * into yt-dlp arguments by `CommandBuilder`.
 *
 * Either explicit format ids (single item) or a [presetMaxHeight] bound (playlist presets) is
 * used; [videoFormatId] null and [presetMaxHeight] null means "best".
 */
@Serializable
data class FormatSelection(
    val kind: MediaKind,
    val qualityLabel: String,
    val videoFormatId: String? = null,
    val audioFormatId: String? = null,
    val presetMaxHeight: Int? = null,
    val container: VideoContainer = VideoContainer.MP4,
    val audioFormat: AudioFormat = AudioFormat.M4A,
    val subtitles: SubtitleSelection? = null,
    val embedMetadata: Boolean = true,
    val embedThumbnail: Boolean = true,
    val estimatedBytes: Long? = null,
)
