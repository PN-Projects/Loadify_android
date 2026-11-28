package io.loadify.core.model.download

import io.loadify.core.model.AppError
import io.loadify.core.model.media.FormatSelection
import io.loadify.core.model.media.MediaKind

/**
 * Durable state of one download. Room is the single source of truth; this is its
 * domain projection. Live progress is merged separately from the in-memory bus.
 *
 * @property uuid stable id for the staging directory and notification tag.
 * @property probeUrl normalised URL handed to the engine (the resolver's output).
 * @property canonicalKey normalised URL, used for duplicate detection.
 * @property engineArgs engine arguments of the resolver attempt that worked (retry profile etc.).
 * @property playlistItem 1-based source position for items without their own URL (carousels).
 * @property totalBytes estimate until the engine reports the real size.
 * @property errorLog redacted engine log tail (≤ 40 lines) for the Failure sheet.
 */
data class DownloadJob(
    val id: JobId,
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
    val finalUri: String?,
    val finalName: String?,
    val totalBytes: Long?,
    val downloadedBytes: Long,
    val status: JobStatus,
    val error: AppError?,
    val errorLog: String?,
    val priority: Int,
    val retryCount: Int,
    val groupId: Long?,
    val groupIndex: Int?,
    val createdAt: Long,
    val startedAt: Long?,
    val finishedAt: Long?,
)
