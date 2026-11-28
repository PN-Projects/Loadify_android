package io.loadify.core.engine.internal

import io.loadify.core.engine.DownloadRequest
import io.loadify.core.engine.ProbeOptions
import io.loadify.core.model.media.AudioFormat
import io.loadify.core.model.media.FormatSelection
import io.loadify.core.model.media.MediaKind
import io.loadify.core.model.media.VideoContainer
import java.io.File

/**
 * Pure translation of domain requests into yt-dlp argument lists.
 *
 * Security: arguments are returned as a list, one token per element, and are never joined into a
 * shell string. The list always ends with `--`; the URL is appended after it by the caller, so a
 * URL can never be parsed as an option. No cookie options are ever produced.
 *
 * Every function is O(a) in the number of produced arguments.
 */
internal object CommandBuilder {
    const val PROGRESS_PREFIX = "LOADIFY_DL"
    const val POSTPROCESS_PREFIX = "LOADIFY_PP"
    const val FIELD_SEPARATOR = "|"

    /** File (inside staging) that yt-dlp writes the final output path(s) to. */
    const val FINAL_PATHS_FILE = ".loadify-final"
    const val TEMP_SUBDIR = "tmp"

    private const val RETRIES = "10"
    private const val SOCKET_TIMEOUT_SEC = "30"
    private const val PROBE_SOCKET_TIMEOUT_SEC = "20"
    private const val CONCURRENT_FRAGMENTS = "4"
    private const val PROGRESS_DELTA_SEC = "0.5"
    private const val ARIA2C_BINARY = "libaria2c.so"
    private const val ANY_BEST = "bv*+ba/b"

    // Must not start with '-': a value like "--" would be read by yt-dlp as end-of-options.
    private val SAFE_SUB_LANG = Regex("[A-Za-z0-9*][A-Za-z0-9_.*-]{0,31}")

    private val DOWNLOAD_TEMPLATE = listOf(
        "progress.status",
        "progress.downloaded_bytes",
        "progress.total_bytes",
        "progress.total_bytes_estimate",
        "progress.speed",
        "progress.eta",
        "info.format_id",
    ).joinToString(FIELD_SEPARATOR, prefix = "download:$PROGRESS_PREFIX$FIELD_SEPARATOR") { "%($it)s" }

    private val POSTPROCESS_TEMPLATE =
        "postprocess:$POSTPROCESS_PREFIX$FIELD_SEPARATOR%(progress.status)s$FIELD_SEPARATOR%(progress.postprocessor)s"

    /** Arguments for a metadata probe. One JSON document on stdout. */
    fun probe(options: ProbeOptions): List<String> = buildList {
        add("-J")
        add("--flat-playlist")
        add("--no-warnings")
        addAll(listOf("--color", "never"))
        addAll(listOf("--socket-timeout", PROBE_SOCKET_TIMEOUT_SEC))
        if (!options.allowPlaylist) add("--no-playlist")
        if (options.forceGeneric) add("--force-generic-extractor")
        addExtractorArgs(options.extractorArgs)
        addAll(options.extraArgs)
        add("--")
    }

    /** Arguments for one download attempt. */
    fun download(request: DownloadRequest): List<String> = buildList {
        addCommon(request)
        addOutput(request.stagingDir, request.filenameTemplate.ytDlpTemplate)
        addNetwork(request)
        addExtractorArgs(request.extractorArgs)
        addAll(request.extraArgs)
        when (request.selection.kind) {
            MediaKind.VIDEO -> addVideo(request.selection, request.formatFallback)
            MediaKind.AUDIO -> addAudio(request.selection, request.formatFallback)
        }
        addEmbedding(request.selection, request.simplifiedPostprocessing)
        addSubtitles(request.selection, request.simplifiedPostprocessing)
        add("--")
    }

    private fun MutableList<String>.addCommon(request: DownloadRequest) {
        addAll(listOf("--newline", "--no-warnings", "--color", "never"))
        // --continue resumes from .part files after pause, process death or reboot.
        addAll(listOf("--continue", "--no-mtime"))
        addAll(listOf("--retries", RETRIES, "--fragment-retries", RETRIES, "--socket-timeout", SOCKET_TIMEOUT_SEC))
        addAll(listOf("-N", CONCURRENT_FRAGMENTS))
        if (request.playlistItem != null) {
            addAll(listOf("--playlist-items", request.playlistItem.toString()))
        } else {
            add("--no-playlist")
        }
        addAll(listOf("--progress-template", DOWNLOAD_TEMPLATE))
        addAll(listOf("--progress-template", POSTPROCESS_TEMPLATE))
        addAll(listOf("--progress-delta", PROGRESS_DELTA_SEC))
    }

    private fun MutableList<String>.addOutput(staging: File, template: String) {
        addAll(listOf("--paths", "home:${staging.absolutePath}"))
        addAll(listOf("--paths", "temp:${File(staging, TEMP_SUBDIR).absolutePath}"))
        addAll(listOf("-o", "$template.%(ext)s"))
        addAll(listOf("--print-to-file", "after_move:filepath", File(staging, FINAL_PATHS_FILE).absolutePath))
    }

    private fun MutableList<String>.addNetwork(request: DownloadRequest) {
        if (request.speedLimitKbps > 0) addAll(listOf("--limit-rate", "${request.speedLimitKbps}K"))
        if (request.turbo) {
            // aria2c for plain HTTP(S); HLS/DASH stay on the native downloader, which handles
            // fragments and resume itself.
            addAll(listOf("--downloader", ARIA2C_BINARY, "--downloader", "dash,m3u8:native"))
        }
    }

    private fun MutableList<String>.addExtractorArgs(value: String) {
        val trimmed = value.trim()
        if (trimmed.isNotEmpty()) addAll(listOf("--extractor-args", trimmed))
    }

    /** Video selector: explicit ids from Options, or a height-bounded preset. */
    internal fun videoSelector(selection: FormatSelection, fallback: Boolean): Pair<String, String?> {
        val height = selection.presetMaxHeight
        val bounded = height?.let { "[height<=$it]" }.orEmpty()
        val video = selection.videoFormatId
        val audio = selection.audioFormatId
        val preset = if (height == null) ANY_BEST else "bv*$bounded+ba/b$bounded/$ANY_BEST"
        val selector = when {
            fallback -> preset
            video != null && audio != null -> "$video+$audio/$video+bestaudio/$video/best"
            video != null -> "$video/best"
            else -> preset
        }
        // Format sort only for presets: resolution first, then MP4-friendly codecs (H.264/AAC).
        val sort = when {
            video != null && !fallback -> null
            selection.container == VideoContainer.MP4 && height != null -> "res:$height,vcodec:h264,acodec:aac"
            height != null -> "res:$height"
            else -> null
        }
        return selector to sort
    }

    private fun MutableList<String>.addVideo(selection: FormatSelection, fallback: Boolean) {
        val (selector, sort) = videoSelector(selection, fallback)
        addAll(listOf("-f", selector))
        if (sort != null) addAll(listOf("-S", sort))
        // "a/b" lets yt-dlp fall back to MKV when the chosen codecs cannot be muxed into MP4.
        val merge = when (selection.container) {
            VideoContainer.MP4 -> "mp4/mkv"
            VideoContainer.MKV -> "mkv"
            VideoContainer.WEBM -> "webm/mkv"
        }
        addAll(listOf("--merge-output-format", merge))
    }

    private fun MutableList<String>.addAudio(selection: FormatSelection, fallback: Boolean) {
        val audio = selection.audioFormatId
        addAll(listOf("-f", if (audio != null && !fallback) "$audio/ba/b" else "ba/b"))
        add("-x")
        val target = selection.audioFormat.ytDlpName
        if (target != null) addAll(listOf("--audio-format", target, "--audio-quality", "0"))
    }

    private fun MutableList<String>.addEmbedding(selection: FormatSelection, simplified: Boolean) {
        if (selection.embedMetadata) add("--embed-metadata")
        if (selection.embedThumbnail && !simplified && supportsThumbnail(selection)) {
            addAll(listOf("--embed-thumbnail", "--convert-thumbnails", "jpg"))
        }
    }

    /** Thumbnails are embedded into audio (M4A/MP3) and MP4 only. */
    internal fun supportsThumbnail(selection: FormatSelection): Boolean = when (selection.kind) {
        MediaKind.AUDIO -> selection.audioFormat == AudioFormat.M4A || selection.audioFormat == AudioFormat.MP3
        MediaKind.VIDEO -> selection.container == VideoContainer.MP4
    }

    private fun MutableList<String>.addSubtitles(selection: FormatSelection, simplified: Boolean) {
        val subs = selection.subtitles ?: return
        val langs = subs.languages.filter { SAFE_SUB_LANG.matches(it) }.distinct()
        if (langs.isEmpty()) return
        add("--write-subs")
        if (subs.includeAutomatic) add("--write-auto-subs")
        addAll(listOf("--sub-langs", langs.joinToString(",")))
        if (subs.embed && !simplified && selection.kind == MediaKind.VIDEO) add("--embed-subs")
    }
}
