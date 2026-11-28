package io.loadify.core.engine.internal

import io.loadify.core.model.download.DownloadStage

/**
 * Parses yt-dlp stdout lines produced with [CommandBuilder]'s progress templates. Lines that
 * don't match are ignored (returns null). O(L) per line, no regex backtracking.
 *
 * Post-processor names map to stages; the bracketed log prefixes (`[Merger]` …) are a fallback
 * for engine versions that don't emit postprocess templates for every step.
 */
internal object OutputLineParser {
    private const val NA = "NA"
    private const val DOWNLOAD_FIELDS = 7

    private val POSTPROCESSOR_STAGES: List<Pair<String, DownloadStage>> = listOf(
        "Merger" to DownloadStage.MERGING,
        "ExtractAudio" to DownloadStage.CONVERTING,
        "VideoConvertor" to DownloadStage.CONVERTING,
        "VideoRemuxer" to DownloadStage.CONVERTING,
        "Fixup" to DownloadStage.CONVERTING,
        "EmbedThumbnail" to DownloadStage.EMBEDDING_META,
        "Metadata" to DownloadStage.EMBEDDING_META,
        "EmbedSubtitle" to DownloadStage.EMBEDDING_META,
    )

    fun parse(line: String): OutputLine? {
        val trimmed = line.trim()
        return when {
            trimmed.startsWith(CommandBuilder.PROGRESS_PREFIX + CommandBuilder.FIELD_SEPARATOR) ->
                parseDownload(trimmed)

            trimmed.startsWith(CommandBuilder.POSTPROCESS_PREFIX + CommandBuilder.FIELD_SEPARATOR) ->
                parsePostprocess(trimmed)

            trimmed.startsWith("[") -> stageFromLogPrefix(trimmed)

            else -> null
        }
    }

    private fun parseDownload(line: String): OutputLine.Download? {
        val fields = line.split(CommandBuilder.FIELD_SEPARATOR).drop(1)
        if (fields.size < DOWNLOAD_FIELDS) return null
        return OutputLine.Download(
            status = fields[0],
            downloadedBytes = fields[1].toLongOrNullLenient(),
            totalBytes = fields[2].toLongOrNullLenient(),
            totalBytesEstimate = fields[3].toLongOrNullLenient(),
            speed = fields[4].toDoubleOrNullLenient(),
            etaSec = fields[5].toLongOrNullLenient(),
            formatId = fields[6],
        )
    }

    private fun parsePostprocess(line: String): OutputLine.Stage? {
        val name = line.substringAfterLast(CommandBuilder.FIELD_SEPARATOR)
        return stageFor(name)?.let(OutputLine::Stage)
    }

    private fun stageFromLogPrefix(line: String): OutputLine.Stage? {
        val name = line.substring(1, line.indexOf(']').takeIf { it > 0 } ?: return null)
        return stageFor(name)?.let(OutputLine::Stage)
    }

    private fun stageFor(name: String): DownloadStage? =
        POSTPROCESSOR_STAGES.firstOrNull { (key, _) -> name.contains(key) }?.second

    /** yt-dlp prints Python numbers (`123`, `123.4`) or `NA`; negative or non-finite values are rejected. */
    private fun String.toDoubleOrNullLenient(): Double? =
        if (this == NA) null else toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }

    private fun String.toLongOrNullLenient(): Long? = toDoubleOrNullLenient()?.toLong()
}
