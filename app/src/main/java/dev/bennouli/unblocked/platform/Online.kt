package dev.bennouli.unblocked.platform

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.core.content.getSystemService
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Tells each time that there is a network: at once if there is one already, and whenever another takes over. */
fun Context.online(): Flow<Unit> = callbackFlow {
    val connectivity = getSystemService<ConnectivityManager>()
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            trySend(Unit)
        }
    }
    connectivity?.registerDefaultNetworkCallback(callback)
    awaitClose { connectivity?.unregisterNetworkCallback(callback) }
}
