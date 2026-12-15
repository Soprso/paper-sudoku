package com.paper.sudoku.data.cloud

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Small connectivity observer used only to resume a pending cloud sync. The
 * app never consults it before local play or local saves.
 */
class ConnectivityMonitor(context: Context) : Connectivity {

    private val manager =
        context.applicationContext.getSystemService(ConnectivityManager::class.java)

    override fun isCurrentlyOnline(): Boolean {
        val network = manager?.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    override val isOnline: Flow<Boolean> = callbackFlow {
        fun emitCurrent() {
            trySend(isCurrentlyOnline())
        }

        emitCurrent()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = emitCurrent()
            override fun onLost(network: Network) = emitCurrent()
            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities
            ) = emitCurrent()
        }
        val registered = runCatching {
            manager?.registerDefaultNetworkCallback(callback)
        }.isSuccess
        awaitClose {
            if (registered) {
                runCatching { manager?.unregisterNetworkCallback(callback) }
            }
        }
    }.distinctUntilChanged()
}
