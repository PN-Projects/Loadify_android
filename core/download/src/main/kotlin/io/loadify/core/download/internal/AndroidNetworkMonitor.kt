package io.loadify.core.download.internal

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.core.content.getSystemService
import dagger.hilt.android.qualifiers.ApplicationContext
import io.loadify.core.download.NetworkMonitor
import io.loadify.core.download.NetworkState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Default-network capabilities as a StateFlow. "Unmetered" (not "transport is Wi-Fi") is what
 * Wi-Fi-only really protects: it also covers unmetered Ethernet and excludes metered hotspots.
 */
@Singleton
internal class AndroidNetworkMonitor @Inject constructor(
    @ApplicationContext context: Context,
) : NetworkMonitor {
    private val manager = requireNotNull(context.getSystemService<ConnectivityManager>())
    private val mutable = MutableStateFlow(read(manager.getNetworkCapabilities(manager.activeNetwork)))

    override val state: StateFlow<NetworkState> = mutable.asStateFlow()

    init {
        manager.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    mutable.value = read(caps)
                }

                override fun onLost(network: Network) {
                    mutable.value = NetworkState(connected = false, unmetered = false)
                }
            },
        )
    }

    private fun read(caps: NetworkCapabilities?): NetworkState {
        if (caps == null) return NetworkState(connected = false, unmetered = false)
        val connected = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        return NetworkState(
            connected,
            unmetered =
                connected && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
        )
    }
}
