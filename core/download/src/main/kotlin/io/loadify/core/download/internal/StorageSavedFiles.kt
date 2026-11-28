package io.loadify.core.download.internal

import io.loadify.core.download.SavedFiles
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.storage.StorageWriter
import javax.inject.Inject

internal class StorageSavedFiles @Inject constructor(private val storage: StorageWriter) : SavedFiles {
    override suspend fun exists(uri: String): Boolean = storage.exists(uri)

    override suspend fun delete(uri: String): Outcome<Unit, AppError> = storage.delete(uri)
}
