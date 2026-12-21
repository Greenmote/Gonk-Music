package com.example.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Snapshot of the active default network, including its handle and transport bitmask so callers
 * can react immediately not only when going online/offline, but also when switching between
 * Wi-Fi, Cellular, Ethernet, and VPN (critical for LAN/remote Plex server reachability).
 */
data class NetworkStateSnapshot(
    val isOnline: Boolean,
    val networkHandle: Long = 0L,
    val transportMask: Int = 0
)

/**
 * Observes real-time device internet connectivity via [ConnectivityManager].
 * Emits updates immediately whenever the device goes offline, comes online, or switches
 * network transports (e.g., Home Wi-Fi -> Cellular or VPN toggle).
 */
object NetworkConnectivityMonitor {

    private const val TRANSPORT_BIT_WIFI = 1 shl 0
    private const val TRANSPORT_BIT_CELLULAR = 1 shl 1
    private const val TRANSPORT_BIT_ETHERNET = 1 shl 2
    private const val TRANSPORT_BIT_VPN = 1 shl 3

    fun currentNetworkState(
        context: Context,
        ignoredLostNetwork: Network? = null
    ): NetworkStateSnapshot {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return NetworkStateSnapshot(isOnline = true)
        val activeNetwork = cm.activeNetwork
            ?: return NetworkStateSnapshot(isOnline = false)
        if (ignoredLostNetwork != null && activeNetwork == ignoredLostNetwork) {
            return NetworkStateSnapshot(isOnline = false)
        }
        val caps = cm.getNetworkCapabilities(activeNetwork)
            ?: return NetworkStateSnapshot(isOnline = false)
        return snapshotFrom(activeNetwork, caps)
    }

    fun isCurrentlyOnline(context: Context): Boolean = currentNetworkState(context).isOnline

    fun observeNetworkState(context: Context): Flow<NetworkStateSnapshot> = callbackFlow {
        val appContext = context.applicationContext
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            trySend(NetworkStateSnapshot(isOnline = true))
            close()
            return@callbackFlow
        }

        fun emitCurrent(ignoredLost: Network? = null) {
            trySend(currentNetworkState(appContext, ignoredLostNetwork = ignoredLost))
        }

        emitCurrent()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                emitCurrent()
            }

            override fun onLost(network: Network) {
                emitCurrent(ignoredLost = network)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                if (cm.activeNetwork == network) {
                    trySend(snapshotFrom(network, networkCapabilities))
                } else {
                    emitCurrent()
                }
            }

            override fun onUnavailable() {
                trySend(NetworkStateSnapshot(isOnline = false))
            }
        }

        val registered = runCatching {
            cm.registerDefaultNetworkCallback(callback)
            true
        }.getOrElse {
            runCatching {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                cm.registerNetworkCallback(request, callback)
                true
            }.getOrDefault(false)
        }

        awaitClose {
            if (registered) {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }.distinctUntilChanged()

    fun observeIsOnline(context: Context): Flow<Boolean> =
        observeNetworkState(context)
            .map { it.isOnline }
            .distinctUntilChanged()

    private fun snapshotFrom(network: Network, caps: NetworkCapabilities): NetworkStateSnapshot {
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isCaptivePortal = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
        var mask = 0
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) mask = mask or TRANSPORT_BIT_WIFI
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) mask = mask or TRANSPORT_BIT_CELLULAR
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) mask = mask or TRANSPORT_BIT_ETHERNET
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) mask = mask or TRANSPORT_BIT_VPN
        val online = hasInternet && !isCaptivePortal && mask != 0
        return NetworkStateSnapshot(
            isOnline = online,
            networkHandle = if (online) network.networkHandle else 0L,
            transportMask = if (online) mask else 0
        )
    }
}
