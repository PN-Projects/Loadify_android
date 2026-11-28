package io.loadify.core.engine.resolve

/**
 * Per-call resolver settings (from user Settings).
 *
 * @property probeTimeoutSec budget for each single attempt.
 * @property totalBudgetSec budget for the whole chain.
 */
data class ResolveSettings(
    val probeTimeoutSec: Int = 45,
    val extractorArgs: String = "",
    val totalBudgetSec: Int = 120,
)
