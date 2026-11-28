package io.loadify.core.data.db

import io.loadify.core.data.repository.NewJob
import io.loadify.core.model.AppError
import io.loadify.core.model.download.Destination
import io.loadify.core.model.download.DestinationType
import io.loadify.core.model.download.DownloadJob
import io.loadify.core.model.download.JobId
import io.loadify.core.model.download.JobStatus

/** Row → domain. A SAF row without a tree URI (only possible through tampering) degrades to MediaStore. */
internal fun DownloadJobEntity.toDomain(): DownloadJob = DownloadJob(
    id = JobId(id),
    uuid = uuid,
    sourceUrl = sourceUrl,
    probeUrl = probeUrl,
    canonicalKey = canonicalKey,
    host = host,
    extractor = extractor,
    title = title,
    uploader = uploader,
    thumbnailUrl = thumbnailUrl,
    durationSec = durationSec,
    mediaKind = mediaKind,
    selection = selection,
    engineArgs = engineArgs,
    playlistItem = playlistItem,
    destination = destinationOf(destType, destUri),
    finalUri = finalUri,
    finalName = finalName,
    totalBytes = totalBytes,
    downloadedBytes = downloadedBytes,
    status = status,
    error = errorCode?.let { AppError.fromPersisted(it, errorDetail) },
    errorLog = errorLog,
    priority = priority,
    retryCount = retryCount,
    groupId = groupId,
    groupIndex = groupIndex,
    createdAt = createdAt,
    startedAt = startedAt,
    finishedAt = finishedAt,
)

internal fun destinationOf(type: DestinationType, uri: String?): Destination = when (type) {
    DestinationType.MEDIASTORE -> Destination.MediaStoreDefault
    DestinationType.SAF_TREE -> uri?.let(Destination::SafTree) ?: Destination.MediaStoreDefault
    DestinationType.LEGACY_PATH -> Destination.LegacyPath(uri ?: "Loadify")
}

internal fun Destination.storedUri(): String? = when (this) {
    Destination.MediaStoreDefault -> null
    is Destination.SafTree -> treeUri
    is Destination.LegacyPath -> relativeDir
}

internal fun NewJob.toEntity(createdAt: Long, groupId: Long?): DownloadJobEntity = DownloadJobEntity(
    uuid = uuid,
    sourceUrl = sourceUrl,
    probeUrl = probeUrl,
    canonicalKey = canonicalKey,
    host = host,
    extractor = extractor,
    title = title,
    uploader = uploader,
    thumbnailUrl = thumbnailUrl,
    durationSec = durationSec,
    mediaKind = mediaKind,
    selection = selection,
    engineArgs = engineArgs,
    playlistItem = playlistItem,
    destType = destination.type,
    destUri = destination.storedUri(),
    finalUri = null,
    finalName = null,
    totalBytes = estimatedBytes,
    status = JobStatus.QUEUED,
    errorCode = null,
    errorDetail = null,
    errorLog = null,
    priority = priority,
    groupId = groupId,
    groupIndex = groupIndex,
    createdAt = createdAt,
    startedAt = null,
    finishedAt = null,
)
