package io.loadify.core.testing

import io.loadify.core.data.settings.SettingsRepository
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** In-memory settings with the same validation as the DataStore implementation. */
class FakeSettingsRepository(initial: Settings = Settings()) : SettingsRepository {
    val current = MutableStateFlow(initial.validated())
    override val settings: StateFlow<Settings> = current

    override suspend fun update(transform: (Settings) -> Settings): Outcome<Settings, AppError> {
        current.update { transform(it).validated() }
        return Outcome.Ok(current.value)
    }
}
