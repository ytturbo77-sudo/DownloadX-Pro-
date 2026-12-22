package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NetworkState(
    val isConnected: Boolean = true,
    val isWifiOrUnmetered: Boolean = true,
)

class NetworkMonitor(context: Context) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _state = MutableStateFlow(readCurrentState())
    val state: StateFlow<NetworkState> = _state.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _state.value = readCurrentState()
        }

        override fun onLost(network: Network) {
            _state.value = readCurrentState()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            _state.value = readCurrentState()
        }
    }

    init {
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(request, callback)
        }
    }

    fun readCurrentState(): NetworkState {
        return runCatching {
            val active = connectivityManager.activeNetwork ?: return NetworkState(false, false)
            val caps = connectivityManager.getNetworkCapabilities(active) ?: return NetworkState(false, false)
            val connected = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val unmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            NetworkState(isConnected = connected, isWifiOrUnmetered = unmetered)
        }.getOrDefault(NetworkState(isConnected = true, isWifiOrUnmetered = true))
    }

    fun canDownload(wifiOnly: Boolean): Boolean {
        val current = readCurrentState()
        return current.isConnected && (!wifiOnly || current.isWifiOrUnmetered)
    }
}
