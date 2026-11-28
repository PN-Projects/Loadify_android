package io.loadify.core.engine.internal

import android.content.Context
import io.loadify.core.engine.resolve.RetryProfiles
import io.loadify.core.engine.resolve.RetryProfilesSource
import io.loadify.core.model.AppError
import io.loadify.core.model.Outcome
import io.loadify.core.model.common.AppDispatchers
import io.loadify.core.model.common.AppLogger
import io.loadify.core.model.outcomeOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Loads `assets/retry_profiles.json` once, off the main thread; a broken asset degrades to no profiles. */
internal class AssetRetryProfilesSource(
    private val context: Context,
    private val dispatchers: AppDispatchers,
    private val logger: AppLogger,
) : RetryProfilesSource {
    private val lock = Mutex()
    private var cached: RetryProfiles? = null

    override suspend fun profiles(): RetryProfiles = lock.withLock {
        cached ?: load().also { cached = it }
    }

    private suspend fun load(): RetryProfiles {
        val text = withContext(dispatchers.io) {
            outcomeOf({ AppError.Unknown(it, "retry_profiles.json missing") }) {
                context.assets.open(ASSET).bufferedReader().use { it.readText() }
            }
        }
        val parsed = when (text) {
            is Outcome.Err -> text
            is Outcome.Ok -> RetryProfiles.parse(text.value)
        }
        return when (parsed) {
            is Outcome.Ok -> parsed.value

            is Outcome.Err -> RetryProfiles.EMPTY.also {
                logger.warn(TAG, "retry profiles unavailable: ${parsed.error.detail}", parsed.error.cause)
            }
        }
    }

    private companion object {
        const val ASSET = "retry_profiles.json"
        const val TAG = "RetryProfiles"
    }
}
