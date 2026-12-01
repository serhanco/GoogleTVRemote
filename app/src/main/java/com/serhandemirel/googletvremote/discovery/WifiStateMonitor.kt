package com.serhandemirel.googletvremote.discovery

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class WifiStatus(
    val isWifiEnabled: Boolean = true,
    val isWifiConnected: Boolean = true
) {
    val isReady: Boolean
        get() = isWifiEnabled && isWifiConnected
}

/**
 * Monitors Wi-Fi hardware state and Wi-Fi network connectivity in real time using
 * [ConnectivityManager.NetworkCallback] and [WifiManager.WIFI_STATE_CHANGED_ACTION].
 */
class WifiStateMonitor(context: Context) {

    private val appContext = context.applicationContext
    private val connectivityManager: ConnectivityManager? =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val wifiManager: WifiManager? =
        appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val lock = Any()
    private val activeWifiNetworks = linkedSetOf<Network>()
    private var started = false
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var wifiStateReceiver: BroadcastReceiver? = null

    private val _status = MutableStateFlow(readCurrentStatusLocked())
    val status: StateFlow<WifiStatus> = _status.asStateFlow()

    fun start() {
        synchronized(lock) {
            if (started) {
                _status.value = readCurrentStatusLocked()
                return
            }
            started = true

            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    synchronized(lock) {
                        activeWifiNetworks.add(network)
                        _status.value = readCurrentStatusLocked()
                    }
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities
                ) {
                    synchronized(lock) {
                        if (networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                            activeWifiNetworks.add(network)
                        } else {
                            activeWifiNetworks.remove(network)
                        }
                        _status.value = readCurrentStatusLocked()
                    }
                }

                override fun onLost(network: Network) {
                    synchronized(lock) {
                        activeWifiNetworks.remove(network)
                        _status.value = readCurrentStatusLocked()
                    }
                }

                override fun onUnavailable() {
                    synchronized(lock) {
                        activeWifiNetworks.clear()
                        _status.value = readCurrentStatusLocked()
                    }
                }
            }
            networkCallback = callback

            runCatching {
                val request = NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .build()
                connectivityManager?.registerNetworkCallback(request, callback)
            }

            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (intent?.action != WifiManager.WIFI_STATE_CHANGED_ACTION) return
                    val wifiState = intent.getIntExtra(
                        WifiManager.EXTRA_WIFI_STATE,
                        WifiManager.WIFI_STATE_UNKNOWN
                    )
                    synchronized(lock) {
                        if (wifiState == WifiManager.WIFI_STATE_DISABLED ||
                            wifiState == WifiManager.WIFI_STATE_DISABLING
                        ) {
                            activeWifiNetworks.clear()
                            _status.value = WifiStatus(
                                isWifiEnabled = false,
                                isWifiConnected = false
                            )
                        } else {
                            _status.value = readCurrentStatusLocked()
                        }
                    }
                }
            }
            wifiStateReceiver = receiver

            runCatching {
                ContextCompat.registerReceiver(
                    appContext,
                    receiver,
                    IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
            }

            _status.value = readCurrentStatusLocked()
        }
    }

    fun stop() {
        synchronized(lock) {
            if (!started) return
            started = false

            networkCallback?.let { cb ->
                runCatching { connectivityManager?.unregisterNetworkCallback(cb) }
            }
            networkCallback = null

            wifiStateReceiver?.let { receiver ->
                runCatching { appContext.unregisterReceiver(receiver) }
            }
            wifiStateReceiver = null

            activeWifiNetworks.clear()
        }
    }

    fun refresh() {
        synchronized(lock) {
            _status.value = readCurrentStatusLocked()
        }
    }

    private fun readCurrentStatusLocked(): WifiStatus {
        val enabled = runCatching { wifiManager?.isWifiEnabled ?: true }.getOrDefault(true)
        if (!enabled) {
            return WifiStatus(isWifiEnabled = false, isWifiConnected = false)
        }
        val connected = activeWifiNetworks.isNotEmpty() || hasActiveWifiTransport()
        return WifiStatus(isWifiEnabled = true, isWifiConnected = connected)
    }

    private fun hasActiveWifiTransport(): Boolean {
        return runCatching {
            val cm = connectivityManager ?: return false
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        }.getOrDefault(false)
    }
}
