package io.loadify.core.engine

import io.loadify.core.model.media.FormatSelection
import io.loadify.core.model.settings.FilenameTemplate
import java.io.File

/**
 * One download attempt. The engine turns this into a yt-dlp argument list; callers
 * never see the command line.
 *
 * @property processId unique per attempt; used to cancel and to tag child processes.
 * @property url the probe URL produced by the resolver (not the raw user input).
 * @property stagingDir private per-job directory (`staging/<uuid>`); yt-dlp writes only here, and
 *   keeps `.part` files for `--continue` resume.
 * @property playlistItem 1-based item to pick when the item has no URL of its own (carousels).
 * @property extraArgs retry-profile arguments that succeeded during probing.
 * @property simplifiedPostprocessing retry mode after POSTPROCESS_FAILED: no thumbnail/subtitle
 *   embedding.
 * @property formatFallback retry mode after FORMAT_UNAVAILABLE: broad selector.
 */
data class DownloadRequest(
    val processId: String,
    val url: String,
    val selection: FormatSelection,
    val stagingDir: File,
    val filenameTemplate: FilenameTemplate,
    val playlistItem: Int? = null,
    val speedLimitKbps: Int = 0,
    val turbo: Boolean = false,
    val extraArgs: List<String> = emptyList(),
    val extractorArgs: String = "",
    val simplifiedPostprocessing: Boolean = false,
    val formatFallback: Boolean = false,
)
