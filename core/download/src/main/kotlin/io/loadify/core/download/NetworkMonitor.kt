package io.loadify.core.download

import kotlinx.coroutines.flow.StateFlow

/**
 * Connectivity facts the download core needs.
 * @property unmetered Wi-Fi or another unmetered network: what "Wi-Fi only" means in practice.
 */
data class NetworkState(val connected: Boolean, val unmetered: Boolean)

interface NetworkMonitor {
    val state: StateFlow<NetworkState>
}
