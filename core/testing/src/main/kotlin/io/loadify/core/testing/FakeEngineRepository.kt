package io.loadify.core.testing

import io.loadify.core.download.EngineRepository
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.settings.EngineVersion

/** [EngineRepository] with a settable version and update result; counts calls. */
class FakeEngineRepository : EngineRepository {
    var version: String? = "2025.11.12"
    var updateResult: Outcome<EngineVersion, AppError> = Outcome.Err(AppError.EngineUpdateFailed())
    var updates = 0
    var autoChecks = 0

    override suspend fun version(): String? = version

    override suspend fun update(): Outcome<EngineVersion, AppError> {
        updates++
        return updateResult
    }

    override suspend fun autoCheckIfDue() {
        autoChecks++
    }
}
