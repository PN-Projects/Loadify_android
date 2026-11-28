package io.loadify.core.engine.resolve

/** Supplies the current [RetryProfiles] (loaded once from assets in production). */
fun interface RetryProfilesSource {
    suspend fun profiles(): RetryProfiles
}
