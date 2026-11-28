package io.loadify.core.engine.resolve

import io.loadify.core.algo.url.WebUrl
import io.loadify.core.model.media.MediaInfo
import io.loadify.core.model.media.RawFormat

/**
 * Direct media detection: by path extension or by a HEAD response's content type.
 * Pure; all functions are O(L).
 */
object DirectMedia {
    private val VIDEO_EXTS = setOf("mp4", "m4v", "mov", "webm", "mkv", "avi", "flv", "ts", "m3u8", "mpd")
    private val AUDIO_EXTS = setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac")
    private val MEDIA_TYPES = setOf("application/vnd.apple.mpegurl", "application/x-mpegurl", "application/dash+xml")
    private const val MAX_TITLE = 200

    /** Lowercase extension of the last path segment, or null. */
    fun extensionOf(url: WebUrl): String? =
        url.pathSegments.lastOrNull()?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.isNotEmpty() }

    fun hasMediaExtension(url: WebUrl): Boolean = extensionOf(url).let { it in VIDEO_EXTS || it in AUDIO_EXTS }

    /** Any `video` or `audio` type, HLS/DASH manifests, or octet-stream with a media extension. */
    fun isMediaResponse(contentType: String?, url: WebUrl): Boolean {
        val type = contentType?.substringBefore(';')?.trim()?.lowercase() ?: return false
        return type.startsWith("video/") || type.startsWith("audio/") || type in MEDIA_TYPES ||
            (type == "application/octet-stream" && hasMediaExtension(url))
    }

    /**
     * Minimal metadata for a direct file: title from `Content-Disposition` or the path, size from
     * `Content-Length`, one "original" format.
     */
    fun mediaInfo(url: WebUrl, contentType: String?, contentLength: Long?, contentDisposition: String?): MediaInfo {
        val ext = extensionOf(url) ?: contentType?.substringAfter('/')?.substringBefore(';')?.trim() ?: "bin"
        val isAudio = ext in AUDIO_EXTS || contentType?.startsWith("audio/") == true
        val title = (filenameFrom(contentDisposition) ?: url.pathSegments.lastOrNull()?.let(::decode))
            ?.substringBeforeLast('.')
            ?.take(MAX_TITLE)
            ?.ifBlank { null }
            ?: url.host
        return MediaInfo(
            id = url.toUrlString(),
            title = title,
            uploader = url.host,
            durationSec = null,
            thumbnailUrl = null,
            isLive = false,
            formats = listOf(
                RawFormat(
                    id = "direct",
                    ext = ext,
                    vcodec = if (isAudio) "none" else null,
                    acodec = null,
                    filesize = contentLength?.takeIf { it > 0 },
                    formatNote = "Original",
                ),
            ),
            subtitles = emptyMap(),
            automaticCaptions = emptyMap(),
            extractor = "direct",
            webpageUrl = url.toUrlString(),
        )
    }

    /** `filename*=UTF-8''name` (RFC 6266) or `filename="name"`. */
    internal fun filenameFrom(disposition: String?): String? {
        if (disposition.isNullOrBlank()) return null
        val parts = disposition.split(';').map(String::trim)
        val extended = parts.firstOrNull { it.startsWith("filename*=", ignoreCase = true) }
            ?.substringAfter('=')?.substringAfter("''")?.let(::decode)
        val plain = parts.firstOrNull { it.startsWith("filename=", ignoreCase = true) }
            ?.substringAfter('=')?.trim('"', ' ')
        return (extended ?: plain)?.substringAfterLast('/')?.substringAfterLast('\\')?.ifBlank { null }
    }

    /**
     * Percent-decodes valid `%XX` sequences and keeps anything malformed verbatim, so it never
     * throws (unlike `URLDecoder`). Invalid UTF-8 becomes U+FFFD. O(L).
     */
    internal fun decode(text: String): String {
        val out = java.io.ByteArrayOutputStream(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            // getOrElse bounds-checks: a trailing "%" or "%A" falls through to the literal branch.
            val hi = if (c == '%') Character.digit(text.getOrElse(i + 1) { ' ' }, HEX) else -1
            val lo = if (hi >= 0) Character.digit(text.getOrElse(i + 2) { ' ' }, HEX) else -1
            if (hi >= 0 && lo >= 0) {
                out.write(hi * HEX + lo)
                i += PERCENT_SEQUENCE
            } else {
                out.write(c.toString().toByteArray(Charsets.UTF_8))
                i++
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private const val HEX = 16
    private const val PERCENT_SEQUENCE = 3
}
