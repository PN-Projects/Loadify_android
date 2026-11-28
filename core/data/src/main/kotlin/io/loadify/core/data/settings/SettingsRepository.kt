package io.loadify.core.data.settings

import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.settings.Settings
import kotlinx.coroutines.flow.Flow

/** User settings as one immutable value. */
interface SettingsRepository {
    /** Always emits a valid [Settings]; unreadable storage yields defaults, never an exception. */
    val settings: Flow<Settings>

    /** Applies [transform] atomically; the stored result is always `validated()`. */
    suspend fun update(transform: (Settings) -> Settings): Outcome<Settings, AppError>
}
