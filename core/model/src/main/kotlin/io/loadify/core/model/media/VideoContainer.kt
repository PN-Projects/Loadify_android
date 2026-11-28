package io.loadify.core.model.media

/** Output container for video (`--merge-output-format`). */
enum class VideoContainer(val label: String, val extension: String, val mime: String) {
    MP4("MP4", "mp4", "video/mp4"),
    MKV("MKV", "mkv", "video/x-matroska"),
    WEBM("WebM", "webm", "video/webm"),
}
