package io.loadify.core.engine

import io.loadify.core.model.media.MediaInfo
import io.loadify.core.model.media.PlaylistInfo

/** Raw outcome of one successful yt-dlp metadata call, before the resolver annotates it. */
sealed interface ProbeData {
    data class Single(val info: MediaInfo) : ProbeData

    data class Playlist(val info: PlaylistInfo) : ProbeData
}
