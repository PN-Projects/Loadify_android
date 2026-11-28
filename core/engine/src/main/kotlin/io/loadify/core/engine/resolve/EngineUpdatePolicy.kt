package io.loadify.core.engine.resolve

import io.loadify.core.model.settings.EngineChannel

/**
 * Gate for the resolver's one automatic engine update. Implemented outside the engine
 * (it needs settings and connectivity); faked in tests.
 */
interface EngineUpdatePolicy {
    /** True when an automatic update may run now: online, and none in the last hour. */
    suspend fun mayAutoUpdate(): Boolean

    /** Records that an automatic update was attempted (success or not), starting the cool-down. */
    suspend fun recordAutoUpdateAttempt()

    suspend fun channel(): EngineChannel
}
