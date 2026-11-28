package io.loadify.core.download.internal

/** Starts the foreground service that keeps the process alive while jobs run. */
internal fun interface ServiceController {
    fun ensureRunning()
}
