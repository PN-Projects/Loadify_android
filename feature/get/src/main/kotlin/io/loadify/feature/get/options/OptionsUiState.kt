package io.loadify.feature.get.options

import androidx.compose.runtime.Immutable
import io.loadify.core.model.AppError
import io.loadify.core.ui.components.SaveLocationUi
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

enum class MediaTab { VIDEO, AUDIO }

/** One quality row: "1080p MP4 [FHD] … 148 MB". */
@Immutable
data class OptionRow(
    val key: String,
    val label: String,
    val container: String,
    val size: String,
    val badge: String?,
    val detail: String?,
)

@Immutable
data class SubtitleRow(val key: String, val label: String, val selected: Boolean)

/** Header block: thumbnail, title and "Uploader · 12:48" (or "24 items" for a playlist). */
@Immutable
data class OptionsHeader(
    val host: String,
    val title: String,
    val meta: String,
    val thumbnailUrl: String?,
    val duration: String?,
    val previewUrl: String?,
)

/**
 * Options screen.
 *
 * @property loading the probe was evicted from the cache and is being re-read.
 * @property error the probe failed or nothing can be downloaded; replaces the content.
 * @property sizeUnknown the selected row has no size at all ("size unknown" caption).
 * @property sheet the Save-location sheet when open.
 * @property busy a download is being queued; the button is disabled meanwhile.
 */
@Immutable
data class OptionsUiState(
    val loading: Boolean = true,
    val error: AppError? = null,
    val header: OptionsHeader? = null,
    val tab: MediaTab = MediaTab.VIDEO,
    val tabs: ImmutableList<MediaTab> = persistentListOf(),
    val rows: ImmutableList<OptionRow> = persistentListOf(),
    val moreRows: ImmutableList<OptionRow> = persistentListOf(),
    val showMore: Boolean = false,
    val selectedKey: String? = null,
    val subtitlesAvailable: Boolean = false,
    val subtitlesOn: Boolean = false,
    val subtitles: ImmutableList<SubtitleRow> = persistentListOf(),
    val embedSubtitles: Boolean = true,
    val canEmbedSubtitles: Boolean = true,
    val saveTo: String = "",
    val buttonLabel: String = "Download",
    val sizeUnknown: Boolean = false,
    val dataHint: String? = null,
    val busy: Boolean = false,
    val sheet: SaveLocationUi? = null,
    val alreadySaved: AlreadySaved? = null,
)

/** The same link was saved before and the file is still there (duplicate detection). */
@Immutable
data class AlreadySaved(val text: String, val uri: String, val mime: String)

/** Why the system folder picker is being opened. */
enum class FolderPurpose { SETTING, THIS_DOWNLOAD }

sealed interface OptionsEffect {
    /** Jobs were queued: open Active and say "Added to queue". */
    data class Queued(val count: Int) : OptionsEffect

    data class PickFolder(val purpose: FolderPurpose) : OptionsEffect

    data class Message(val text: String) : OptionsEffect

    data class PlayPreview(val url: String) : OptionsEffect

    data class OpenFile(val uri: String, val mime: String) : OptionsEffect
}
