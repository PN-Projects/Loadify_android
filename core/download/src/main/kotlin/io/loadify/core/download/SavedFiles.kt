package io.loadify.core.download

import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome

/** Finished files as History sees them: still there, and deletable on request. */
interface SavedFiles {
    /** False when the file was deleted or moved elsewhere, or access to it was revoked. */
    suspend fun exists(uri: String): Boolean

    /** Deletes a file Loadify saved. Only ever called on an explicit user action. */
    suspend fun delete(uri: String): Outcome<Unit, AppError>
}
