package io.loadify.core.testing

import io.loadify.core.download.SavedFiles
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import java.util.concurrent.CopyOnWriteArrayList

/** Every URI exists unless listed in [missing]; deletions are recorded and can be made to fail. */
class FakeSavedFiles : SavedFiles {
    val missing: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    val deleted = CopyOnWriteArrayList<String>()
    var deleteError: AppError? = null

    override suspend fun exists(uri: String): Boolean = uri !in missing && uri !in deleted

    override suspend fun delete(uri: String): Outcome<Unit, AppError> {
        deleteError?.let { return Outcome.Err(it) }
        deleted += uri
        return Outcome.Ok(Unit)
    }
}
