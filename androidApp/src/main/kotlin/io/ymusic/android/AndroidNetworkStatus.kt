package io.ymusic.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.provider.Settings
import io.ymusic.ui.NetworkStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

private const val RECHECK_MS = 5_000L

/** The device's connectivity for the app's lifetime: system callbacks, plus a recheck every 5 seconds while disconnected. */
internal fun androidNetworkStatus(context: Context, scope: CoroutineScope): NetworkStatus {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    fun online(): Boolean = manager?.activeNetwork?.let { manager.getNetworkCapabilities(it) }
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ?: (manager == null)
    fun airplane(): Boolean = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
    val connected = MutableStateFlow(online())
    val airplaneMode = MutableStateFlow(airplane())
    val recheck = {
        connected.value = online()
        airplaneMode.value = airplane()
    }
    manager?.registerDefaultNetworkCallback(
        object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = recheck()

            override fun onLost(network: Network) = recheck()

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) = recheck()
        },
    )
    context.registerReceiver(
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = recheck()
        },
        IntentFilter(Intent.ACTION_AIRPLANE_MODE_CHANGED),
    )
    scope.launch {
        while (true) {
            delay(RECHECK_MS)
            if (!connected.value) recheck()
        }
    }
    return NetworkStatus(connected, airplaneMode, recheck)
}
