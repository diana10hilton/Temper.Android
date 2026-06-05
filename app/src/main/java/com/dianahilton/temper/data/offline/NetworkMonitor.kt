package com.dianahilton.temper.data.offline

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Publishes real-time connectivity, ported from iOS `NetworkMonitor` (NWPathMonitor).
 * [isConnected] tracks whether the default network has internet capability; the app
 * observes it to drain the offline queue when the network returns (a false→true edge,
 * the analogue of iOS's `temperNetworkRestored`).
 *
 * Requires `ACCESS_NETWORK_STATE`. Process-wide singleton; [init] is idempotent.
 */
object NetworkMonitor {
    private val _isConnected = MutableStateFlow(true)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    @Volatile private var started = false

    fun init(context: Context) {
        if (started) return
        started = true
        val cm = context.applicationContext
            .getSystemService(ConnectivityManager::class.java) ?: return
        // Seed from the current network so the first read reflects reality rather than an
        // optimistic "true".
        _isConnected.value = cm.activeNetwork
            ?.let { cm.getNetworkCapabilities(it) }
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                _isConnected.value = true
            }

            override fun onLost(network: Network) {
                _isConnected.value = false
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                _isConnected.value = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }
        })
    }
}
