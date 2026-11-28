package io.loadify.core.model.common

import kotlinx.coroutines.CoroutineDispatcher

/**
 * Dispatchers are injected, never referenced statically.
 *
 * @property engine bounded dispatcher for blocking yt-dlp calls
 *   (`Dispatchers.IO.limitedParallelism(maxParallel + 2)`), so engine work can never starve
 *   other IO.
 */
data class AppDispatchers(
    val main: CoroutineDispatcher,
    val default: CoroutineDispatcher,
    val io: CoroutineDispatcher,
    val engine: CoroutineDispatcher,
)
