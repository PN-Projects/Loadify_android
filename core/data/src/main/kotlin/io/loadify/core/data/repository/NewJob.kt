package io.loadify.core.data.repository

import io.loadify.core.model.download.Destination
import io.loadify.core.model.media.FormatSelection
import io.loadify.core.model.media.MediaKind

/** Everything needed to create a `QUEUED` job; ids, status and timestamps are assigned on insert. */
data class NewJob(
    val uuid: String,
    val sourceUrl: String,
    val probeUrl: String,
    val canonicalKey: String,
    val host: String,
    val extractor: String?,
    val title: String,
    val uploader: String?,
    val thumbnailUrl: String?,
    val durationSec: Long?,
    val mediaKind: MediaKind,
    val selection: FormatSelection,
    val engineArgs: List<String>,
    val playlistItem: Int?,
    val destination: Destination,
    val estimatedBytes: Long?,
    val priority: Int = 0,
    val groupIndex: Int? = null,
)
