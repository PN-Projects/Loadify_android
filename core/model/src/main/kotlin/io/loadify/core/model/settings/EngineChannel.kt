package io.loadify.core.model.settings

/** yt-dlp release channel used for engine updates. */
enum class EngineChannel(val label: String) {
    STABLE("Stable"),
    NIGHTLY("Nightly"),
}
