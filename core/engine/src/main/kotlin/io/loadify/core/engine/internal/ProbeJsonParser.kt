package io.loadify.core.engine.internal

import io.loadify.core.engine.ProbeData
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.media.MediaInfo
import io.loadify.core.model.media.PlaylistEntry
import io.loadify.core.model.media.PlaylistInfo
import io.loadify.core.model.media.RawFormat
import io.loadify.core.model.media.SubtitleTrack
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * Turns yt-dlp `-J` output into domain types. yt-dlp JSON is untrusted input
 *: decoding is lenient about types, every string is length-capped, entry counts
 * are bounded, and nothing here throws.
 *
 * O(n) in the JSON size; the tree is walked once.
 */
internal object ProbeJsonParser {
    const val MAX_JSON_CHARS = 64 * 1024 * 1024
    const val MAX_ENTRIES = 10_000
    private const val MAX_TITLE = 300
    private const val MAX_NAME = 120
    private const val MAX_URL = 4096
    private const val MAX_THUMB_WIDTH = 1280
    private const val MAX_PREVIEW_HEIGHT = 720
    private const val MAX_SUB_LANGS = 400

    private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "avif")
    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
    }

    fun parse(text: String, requestedUrl: String): Outcome<ProbeData, AppError> {
        if (text.length > MAX_JSON_CHARS) return Outcome.Err(AppError.Unknown(detail = "probe output too large"))
        val root = try {
            json.parseToJsonElement(text.trim()) as? JsonObject
        } catch (e: SerializationException) {
            return Outcome.Err(AppError.ExtractorBroken(cause = e, detail = "unreadable probe output"))
        } catch (e: IllegalArgumentException) {
            return Outcome.Err(AppError.ExtractorBroken(cause = e, detail = "unreadable probe output"))
        } ?: return Outcome.Err(AppError.ExtractorBroken(detail = "probe output is not an object"))

        return when (root.str("_type")) {
            "playlist", "multi_video" -> parsePlaylist(root, requestedUrl)
            else -> parseSingle(root, requestedUrl)
        }
    }

    private fun parsePlaylist(root: JsonObject, requestedUrl: String): Outcome<ProbeData, AppError> {
        val webpage = root.url("webpage_url") ?: root.url("original_url") ?: requestedUrl
        val rawEntries = (root["entries"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().take(MAX_ENTRIES)
        if (rawEntries.isNotEmpty() && rawEntries.all(::isImageOnly)) {
            return Outcome.Err(AppError.PhotoOnly(detail = "all ${rawEntries.size} items are images"))
        }
        // `index` is the 1-based position in the source (not after filtering images out), because
        // --playlist-items addresses source positions.
        val entries = rawEntries.withIndex().filterNot { isImageOnly(it.value) }.map { (i, e) ->
            // Carousel slides often point back at the post itself: those need --playlist-items.
            val ownUrl = (e.url("webpage_url") ?: e.url("url"))?.takeIf { it != webpage }
            PlaylistEntry(
                index = i + 1,
                id = e.str("id") ?: "${i + 1}",
                title = e.str("title")?.take(MAX_TITLE) ?: "Item ${i + 1}",
                url = ownUrl ?: webpage,
                durationSec = e.num("duration")?.toLong(),
                thumbnailUrl = bestThumbnail(e),
                sizeEstimateBytes = e.num("filesize")?.toLong() ?: e.num("filesize_approx")?.toLong(),
                requiresPlaylistIndex = ownUrl == null,
            )
        }
        if (entries.isEmpty()) return Outcome.Err(AppError.NoFormats(detail = "empty playlist"))
        return Outcome.Ok(
            ProbeData.Playlist(
                PlaylistInfo(
                    id = root.str("id") ?: webpage,
                    title = root.str("title")?.take(MAX_TITLE) ?: "Playlist",
                    uploader = (root.str("uploader") ?: root.str("channel"))?.take(MAX_NAME),
                    webpageUrl = webpage,
                    entries = entries,
                ),
            ),
        )
    }

    private fun parseSingle(root: JsonObject, requestedUrl: String): Outcome<ProbeData, AppError> {
        val liveStatus = root.str("live_status")
        if (root.bool("is_live") == true || liveStatus == "is_live" || liveStatus == "is_upcoming") {
            return Outcome.Err(AppError.LiveUnsupported(detail = liveStatus ?: "is_live"))
        }
        val formats = parseFormats(root)
        if (formats.isEmpty()) {
            val ext = root.str("ext")?.lowercase()
            return Outcome.Err(
                if (ext in IMAGE_EXTS) AppError.PhotoOnly(detail = "image post") else AppError.NoFormats(),
            )
        }
        val info = MediaInfo(
            id = root.str("id") ?: requestedUrl,
            title = (root.str("title") ?: root.str("fulltitle"))?.take(MAX_TITLE)?.ifBlank { null } ?: "Untitled",
            uploader = (root.str("uploader") ?: root.str("channel") ?: root.str("creator"))?.take(MAX_NAME),
            durationSec = root.num("duration")?.toLong(),
            thumbnailUrl = bestThumbnail(root),
            isLive = false,
            formats = formats,
            subtitles = parseSubtitles(root["subtitles"], automatic = false),
            automaticCaptions = parseSubtitles(root["automatic_captions"], automatic = true),
            extractor = root.str("extractor_key") ?: root.str("extractor"),
            webpageUrl = root.url("webpage_url") ?: requestedUrl,
            directPlayableUrl = previewUrl(root),
        )
        return Outcome.Ok(ProbeData.Single(info))
    }

    /** Pre-filter: drops storyboards, images and formats without an id. */
    private fun parseFormats(root: JsonObject): List<RawFormat> {
        val array = root["formats"] as? JsonArray
        val list = array?.filterIsInstance<JsonObject>()?.mapNotNull(::toRawFormat).orEmpty()
        if (list.isNotEmpty() || array != null) return list
        // Single-format results (direct files via the generic extractor) carry fields on the root.
        return listOfNotNull(toRawFormat(root))
    }

    private fun toRawFormat(o: JsonObject): RawFormat? {
        val id = o.str("format_id") ?: return null
        val ext = o.str("ext")?.lowercase() ?: return null
        val vcodec = o.str("vcodec")
        val acodec = o.str("acodec")
        val isStoryboard = id.startsWith("sb") || ext == "mhtml"
        val isImage = ext in IMAGE_EXTS && (vcodec == null || vcodec == "none") && (acodec == null || acodec == "none")
        if (isStoryboard || isImage) return null
        return RawFormat(
            id = id,
            ext = ext,
            vcodec = vcodec,
            acodec = acodec,
            width = o.num("width")?.toInt(),
            height = o.num("height")?.toInt(),
            fps = o.num("fps"),
            tbr = o.num("tbr"),
            abr = o.num("abr"),
            filesize = o.num("filesize")?.toLong()?.takeIf { it > 0 },
            filesizeApprox = o.num("filesize_approx")?.toLong()?.takeIf { it > 0 },
            protocol = o.str("protocol"),
            formatNote = o.str("format_note")?.take(MAX_NAME),
        )
    }

    private fun isImageOnly(entry: JsonObject): Boolean {
        val ext = entry.str("ext")?.lowercase()
        val formats = entry["formats"] as? JsonArray
        return when {
            formats != null -> formats.isNotEmpty() &&
                formats.filterIsInstance<JsonObject>().none { toRawFormat(it) != null }

            else -> ext in IMAGE_EXTS
        }
    }

    /** Largest thumbnail not wider than 1280 px; falls back to `thumbnail`. O(t). */
    private fun bestThumbnail(o: JsonObject): String? {
        val thumbs = (o["thumbnails"] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
        val best = thumbs
            .mapNotNull { t -> t.url("url")?.let { it to (t.num("width")?.toInt() ?: 0) } }
            .filter { it.second <= MAX_THUMB_WIDTH }
            .maxByOrNull { it.second }
        return best?.first ?: o.url("thumbnail")
    }

    /** A muxed progressive HTTPS stream ≤ 720p the system player can open as a preview. */
    private fun previewUrl(root: JsonObject): String? {
        val formats = (root["formats"] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
        return formats
            .filter { f ->
                f.str("protocol") == "https" && f.str("vcodec").let { it != null && it != "none" } &&
                    f.str("acodec").let { it != null && it != "none" } &&
                    (f.num("height")?.toInt() ?: Int.MAX_VALUE) <= MAX_PREVIEW_HEIGHT
            }
            .maxByOrNull { it.num("height") ?: 0.0 }
            ?.url("url")
    }

    private fun parseSubtitles(element: JsonElement?, automatic: Boolean): Map<String, SubtitleTrack> {
        val obj = element as? JsonObject ?: return emptyMap()
        return obj.entries.asSequence().take(MAX_SUB_LANGS).mapNotNull { (lang, value) ->
            val tracks = (value as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
            if (tracks.isEmpty() || lang == "live_chat") return@mapNotNull null
            lang to SubtitleTrack(
                language = lang,
                name = tracks.firstNotNullOfOrNull { it.str("name") }?.take(MAX_NAME),
                automatic = automatic,
                formats = tracks.mapNotNull { it.str("ext") }.distinct(),
            )
        }.toMap()
    }

    // --- lenient accessors: wrong types read as null instead of throwing ---

    private fun JsonObject.primitive(key: String): JsonPrimitive? = (this[key] as? JsonPrimitive)?.takeIf {
        it !is JsonNull
    }

    private fun JsonObject.str(key: String): String? = primitive(key)?.content?.takeIf { it.isNotBlank() }

    private fun JsonObject.num(key: String): Double? =
        primitive(key)?.let { it.doubleOrNull ?: it.content.toDoubleOrNull() }?.takeIf { it.isFinite() && it >= 0 }

    private fun JsonObject.bool(key: String): Boolean? = primitive(key)?.booleanOrNull

    private fun JsonObject.url(key: String): String? =
        str(key)?.takeIf { (it.startsWith("https://") || it.startsWith("http://")) && it.length <= MAX_URL }
}
