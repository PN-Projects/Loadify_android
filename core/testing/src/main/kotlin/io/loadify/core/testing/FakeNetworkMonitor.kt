package io.loadify.core.testing

import io.loadify.core.download.NetworkMonitor
import io.loadify.core.download.NetworkState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Connectivity under test control. */
class FakeNetworkMonitor(initial: NetworkState = NetworkState(connected = true, unmetered = true)) : NetworkMonitor {
    val current = MutableStateFlow(initial)
    override val state: StateFlow<NetworkState> = current
}
