package io.loadify.core.model.common

/**
 * Local-only logging: writes to a size-capped ring file, never to the network.
 * Callers pass already-redacted text (see `Redactor`); implementations must not throw.
 */
interface AppLogger {
    fun debug(tag: String, message: String)

    fun info(tag: String, message: String)

    fun warn(tag: String, message: String, error: Throwable? = null)

    fun error(tag: String, message: String, error: Throwable? = null)
}
