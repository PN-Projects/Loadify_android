package io.loadify.core.storage.internal

import io.loadify.core.algo.storage.FileNames
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.outcomeOf
import io.loadify.core.storage.SavedFile
import java.io.File
import java.io.FileInputStream
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * The shared save protocol. Guarantees: the destination never shows a partial
 * file (pending until verified), a failed or cancelled copy is discarded, and the staged source is
 * never touched (the caller deletes staging only after success).
 */
internal object Finalizer {

    suspend fun save(sink: Sink, src: File, desiredName: String, mime: String): Outcome<SavedFile, AppError> {
        if (!src.isFile) return Outcome.Err(AppError.PostprocessFailed(detail = "staged file missing"))
        val expected = src.length()
        return outcomeOf(StorageErrors::map) {
            val name = uniqueName(desiredName, sink.existingNames())
            val pending = sink.create(name, mime)
            try {
                FileInputStream(src).use { input ->
                    pending.open().use { output -> StreamCopier.copy(input, output, expected) }
                }
                val published = pending.publish()
                SavedFile(published.uri, published.displayName, expected, "${sink.displayDir}/${published.displayName}")
            } catch (t: Throwable) {
                // Covers cancellation too: never leave a half-written entry behind.
                withContext(NonCancellable) { pending.discard() }
                throw t
            }
        }
    }

    /** Sanitised, then de-duplicated against one directory listing (case-insensitive). O(L + k). */
    fun uniqueName(desired: String, existingLowercase: Set<String>): String =
        FileNames.unique(FileNames.sanitize(desired)) { it.lowercase() in existingLowercase }
}
