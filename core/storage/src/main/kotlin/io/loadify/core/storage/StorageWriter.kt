package io.loadify.core.storage

import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.download.Destination
import io.loadify.core.model.media.MediaKind
import java.io.File

/**
 * The one place that writes user-visible files. Downloads land in private staging
 * first; [save] streams the finished file to its destination atomically (pending →
 * published) and never leaves a partial file behind on failure.
 */
interface StorageWriter {
    /** `staging/<uuid>` on the largest app-private volume. Created on demand. */
    fun stagingDir(uuid: String): File

    /** Names of existing staging directories (for the janitor's set difference). */
    fun stagingUuids(): Set<String>

    /** Deletes `staging/<uuid>` recursively. Idempotent. */
    fun deleteStaging(uuid: String)

    fun freeStagingBytes(): Long

    /** Free bytes at [dest], or `Ok(null)` when the volume cannot be determined (some SAF providers). */
    suspend fun freeBytes(dest: Destination): Outcome<Long?, AppError>

    /** DEST_INVALID when the destination can no longer be written (revoked folder, missing permission). */
    suspend fun validate(dest: Destination): Outcome<Unit, AppError>

    /**
     * Copies [src] to [dest] under a sanitised, collision-free version of [desiredName].
     * [kind] picks the MediaStore collection; `null` means a sidecar file (subtitles).
     */
    suspend fun save(
        src: File,
        dest: Destination,
        desiredName: String,
        kind: MediaKind?,
    ): Outcome<SavedFile, AppError>

    suspend fun delete(uri: String): Outcome<Unit, AppError>

    suspend fun exists(uri: String): Boolean
}

/**
 * @property uri content or file URI of the saved file.
 * @property displayPath human-readable location, e.g. "Movies/Loadify/Clip.mp4".
 */
data class SavedFile(val uri: String, val displayName: String, val sizeBytes: Long, val displayPath: String)
