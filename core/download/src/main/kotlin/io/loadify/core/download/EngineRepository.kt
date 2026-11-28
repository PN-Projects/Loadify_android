package io.loadify.core.download

import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.settings.EngineVersion

/** Engine version and updates for Settings. */
interface EngineRepository {
    suspend fun version(): String?

    /** Manual "Check for update" on the user's channel. Refused while downloads run. */
    suspend fun update(): Outcome<EngineVersion, AppError>

    /** At most once per 24 h, on an unmetered network, never during downloads (when enabled). */
    suspend fun autoCheckIfDue()
}
