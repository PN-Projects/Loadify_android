package io.loadify.feature.get.navigation

/** App-level callbacks the Get flow needs; the app decides what they do. */
data class GetFlowCallbacks(
    /** Jobs were queued: open Active and show "Added to queue". */
    val onQueued: (count: Int) -> Unit,
    val onOpenSettings: () -> Unit,
    val onMessage: (String) -> Unit,
)
