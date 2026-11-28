package io.loadify.core.model.settings

/**
 * Result of an engine update: the version before and after.
 * [updated] is false when the engine was already current.
 */
data class EngineVersion(
    val previous: String?,
    val current: String,
    val updated: Boolean,
)
