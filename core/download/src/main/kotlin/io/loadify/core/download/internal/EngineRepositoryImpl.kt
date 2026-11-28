package io.loadify.core.download.internal

import io.loadify.core.data.settings.SettingsRepository
import io.loadify.core.download.EngineRepository
import io.loadify.core.download.NetworkMonitor
import io.loadify.core.engine.YtDlpEngine
import io.loadify.core.engine.resolve.EngineUpdatePolicy
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.AppLogger
import io.loadify.core.model.common.Clock
import io.loadify.core.model.onOk
import io.loadify.core.model.settings.EngineChannel
import io.loadify.core.model.settings.EngineVersion
import javax.inject.Inject
import kotlinx.coroutines.flow.first

internal class EngineRepositoryImpl @Inject constructor(
    private val engine: YtDlpEngine,
    private val settings: SettingsRepository,
    private val network: NetworkMonitor,
    private val coordinator: DownloadCoordinator,
    private val clock: Clock,
    private val logger: AppLogger,
) : EngineRepository, EngineUpdatePolicy {

    override suspend fun version(): String? = engine.version()

    override suspend fun update(): Outcome<EngineVersion, AppError> {
        if (!coordinator.state.value.idle) return Outcome.Err(AppError.EngineBusy())
        val channel = settings.settings.first().engineChannel
        return engine.update(channel).onOk { recordAutoUpdateAttempt() }
    }

    override suspend fun autoCheckIfDue() {
        val s = settings.settings.first()
        val due = s.engineAutoCheck && clock.nowMillis() - s.engineLastCheck >= DAY_MS
        // Only on unmetered networks and never while downloads run.
        val quiet = network.state.value.unmetered && coordinator.state.value.idle
        if (!due || !quiet) return
        recordAutoUpdateAttempt()
        when (val result = engine.update(s.engineChannel)) {
            is Outcome.Ok -> logger.info(TAG, "auto-check: ${result.value.previous} -> ${result.value.current}")
            is Outcome.Err -> logger.warn(TAG, "auto-check failed: ${result.error.code}")
        }
    }

    // --- EngineUpdatePolicy (resolver self-heal) ---

    override suspend fun mayAutoUpdate(): Boolean {
        val last = settings.settings.first().engineLastCheck
        return network.state.value.connected && clock.nowMillis() - last >= HOUR_MS && coordinator.state.value.idle
    }

    override suspend fun recordAutoUpdateAttempt() {
        settings.update { it.copy(engineLastCheck = clock.nowMillis()) }
    }

    override suspend fun channel(): EngineChannel = settings.settings.first().engineChannel

    private companion object {
        const val TAG = "EngineRepo"
        const val HOUR_MS = 60L * 60 * 1000
        const val DAY_MS = 24 * HOUR_MS
    }
}
