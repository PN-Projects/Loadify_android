package io.loadify.core.testing

import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.download.Destination
import io.loadify.core.model.media.MediaKind
import io.loadify.core.storage.SavedFile
import io.loadify.core.storage.StorageWriter
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/**
 * File-system-backed [StorageWriter] under [root]: staging in `root/staging`, saved files in
 * `root/saved`. Failures can be injected per operation.
 */
class FakeStorageWriter(private val root: File) : StorageWriter {
    var invalidDestination: AppError? = null
    var saveError: AppError? = null
    var freeStaging: Long = Long.MAX_VALUE
    var freeDestination: Long? = Long.MAX_VALUE
    val saved = CopyOnWriteArrayList<SavedFile>()

    private val staging = File(root, "staging")
    private val destination = File(root, "saved")

    override fun stagingDir(uuid: String): File = File(staging, uuid).apply { mkdirs() }

    override fun stagingUuids(): Set<String> = staging.list().orEmpty().toSet()

    override fun deleteStaging(uuid: String) {
        File(staging, uuid).deleteRecursively()
    }

    override fun freeStagingBytes(): Long = freeStaging

    override suspend fun freeBytes(dest: Destination): Outcome<Long?, AppError> = Outcome.Ok(freeDestination)

    override suspend fun validate(dest: Destination): Outcome<Unit, AppError> =
        invalidDestination?.let { Outcome.Err(it) } ?: Outcome.Ok(Unit)

    override suspend fun save(
        src: File,
        dest: Destination,
        desiredName: String,
        kind: MediaKind?,
    ): Outcome<SavedFile, AppError> {
        (invalidDestination ?: saveError)?.let { return Outcome.Err(it) }
        destination.mkdirs()
        val target = File(destination, desiredName)
        src.copyTo(target, overwrite = true)
        val file = SavedFile(target.toURI().toString(), target.name, target.length(), "saved/${target.name}")
        saved += file
        return Outcome.Ok(file)
    }

    override suspend fun delete(uri: String): Outcome<Unit, AppError> = Outcome.Ok(Unit)

    override suspend fun exists(uri: String): Boolean = true
}
