package io.loadify.core.engine.internal

import java.io.File

/**
 * Locates a finished job's files inside its staging directory.
 *
 * Primary source is the path list yt-dlp writes via `--print-to-file after_move:filepath`;
 * the fallback scans staging for the largest finished media file. Paths are confined to the
 * staging directory (canonical-path check), so a hostile file name can never point elsewhere.
 * O(f) in the number of files in staging.
 */
internal object FinalOutputs {
    private val PARTIAL_SUFFIXES = listOf(".part", ".ytdl", ".temp", ".tmp")
    private val SIDECAR_EXTS = setOf("vtt", "srt", "ass", "ssa", "lrc", "ttml")

    fun collect(staging: File): List<File> {
        val root = staging.canonicalFile
        val printed = File(root, CommandBuilder.FINAL_PATHS_FILE)
            .takeIf { it.isFile }
            ?.readLines()
            .orEmpty()
            .map { File(it.trim()).canonicalFile }
            .filter { it.isFile && it.isInside(root) }
            .distinct()
        val primary = printed.firstOrNull() ?: largestMedia(root) ?: return emptyList()
        val sidecars = root.listFiles().orEmpty().filter {
            it.isFile && it.extension.lowercase() in SIDECAR_EXTS &&
                it != primary
        }
        return listOf(primary) + (printed.drop(1) + sidecars).distinct().filter { it != primary }
    }

    private fun largestMedia(root: File): File? = root.listFiles().orEmpty()
        .filter { f ->
            f.isFile && f.name != CommandBuilder.FINAL_PATHS_FILE &&
                PARTIAL_SUFFIXES.none { f.name.endsWith(it) } && f.extension.lowercase() !in SIDECAR_EXTS &&
                f.extension.lowercase() !in setOf("jpg", "jpeg", "png", "webp", "json")
        }
        .maxByOrNull { it.length() }

    private fun File.isInside(root: File): Boolean = path.startsWith(root.path + File.separator)
}
