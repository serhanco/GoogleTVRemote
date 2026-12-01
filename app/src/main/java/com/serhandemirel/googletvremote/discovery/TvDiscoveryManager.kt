package com.serhandemirel.googletvremote.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.InetAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors

data class DiscoveredTv(
    val name: String,
    val host: String,
    val port: Int = 6466,
    val serviceName: String = name,
    val bluetoothMac: String? = null
) {
    val pairingPort: Int get() = port + 1
}

/**
 * Discovers Android TV / Google TV devices on the local network advertising
 * `_androidtvremote2._tcp.` via Android's [NsdManager], acquiring a [WifiManager.MulticastLock]
 * while actively scanning.
 */
class TvDiscoveryManager(context: Context) {

    private val appContext = context.applicationContext
    private val nsdManager: NsdManager? =
        appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val wifiManager: WifiManager? =
        appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val lock = Any()
    private val callbackExecutor = Executors.newSingleThreadExecutor()

    private val _discoveredTvs = MutableStateFlow<List<DiscoveredTv>>(emptyList())
    val discoveredTvs: StateFlow<List<DiscoveredTv>> = _discoveredTvs.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private val discoveredByService = linkedMapOf<String, DiscoveredTv>()
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    // API 34+ active service info callbacks
    private val activeInfoCallbacks = mutableMapOf<String, Any>()

    // API < 34 sequential resolve queue (NsdManager.resolveService cannot run concurrently)
    private val legacyResolveQueue = ArrayDeque<NsdServiceInfo>()
    private var legacyResolving = false

    fun startDiscovery() {
        val manager = nsdManager ?: return
        synchronized(lock) {
            if (_isDiscovering.value) return
            discoveredByService.clear()
            _discoveredTvs.value = emptyList()
            acquireMulticastLock()

            val listener = object : NsdManager.DiscoveryListener {
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    stopDiscovery()
                }

                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                    _isDiscovering.value = false
                }

                override fun onDiscoveryStarted(serviceType: String) {
                    _isDiscovering.value = true
                }

                override fun onDiscoveryStopped(serviceType: String) {
                    _isDiscovering.value = false
                }

                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    if (!serviceInfo.serviceType.contains(SERVICE_TYPE_PREFIX)) return
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        registerInfoCallbackApi34(manager, serviceInfo)
                    } else {
                        enqueueLegacyResolve(manager, serviceInfo)
                    }
                }

                override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                    synchronized(lock) {
                        discoveredByService.remove(serviceInfo.serviceName)
                        publishDiscoveredLocked()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            unregisterInfoCallbackApi34Locked(manager, serviceInfo.serviceName)
                        }
                    }
                }
            }

            discoveryListener = listener
            try {
                manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
                _isDiscovering.value = true
            } catch (_: Exception) {
                discoveryListener = null
                releaseMulticastLock()
                _isDiscovering.value = false
            }
        }
    }

    fun stopDiscovery() {
        val manager = nsdManager
        synchronized(lock) {
            discoveryListener?.let { listener ->
                try {
                    manager?.stopServiceDiscovery(listener)
                } catch (_: Exception) {
                    // Already stopped or not registered.
                }
            }
            discoveryListener = null

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && manager != null) {
                val keys = activeInfoCallbacks.keys.toList()
                for (key in keys) {
                    unregisterInfoCallbackApi34Locked(manager, key)
                }
            }
            legacyResolveQueue.clear()
            legacyResolving = false
            releaseMulticastLock()
            _isDiscovering.value = false
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun registerInfoCallbackApi34(manager: NsdManager, serviceInfo: NsdServiceInfo) {
        val serviceName = serviceInfo.serviceName
        synchronized(lock) {
            if (activeInfoCallbacks.containsKey(serviceName)) return
            val callback = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                    synchronized(lock) { activeInfoCallbacks.remove(serviceName) }
                }

                override fun onServiceUpdated(updated: NsdServiceInfo) {
                    val addresses = updated.hostAddresses
                    val preferred = selectPreferredAddress(addresses) ?: return
                    val tv = buildDiscoveredTv(updated, preferred)
                    synchronized(lock) {
                        discoveredByService[updated.serviceName] = tv
                        publishDiscoveredLocked()
                    }
                }

                override fun onServiceLost() {
                    synchronized(lock) {
                        discoveredByService.remove(serviceName)
                        publishDiscoveredLocked()
                    }
                }

                override fun onServiceInfoCallbackUnregistered() {
                    synchronized(lock) { activeInfoCallbacks.remove(serviceName) }
                }
            }
            try {
                manager.registerServiceInfoCallback(serviceInfo, callbackExecutor, callback)
                activeInfoCallbacks[serviceName] = callback
            } catch (_: Exception) {
                // Ignore registration errors if discovery stopped concurrently.
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun unregisterInfoCallbackApi34Locked(manager: NsdManager, serviceName: String) {
        val cb = activeInfoCallbacks.remove(serviceName) as? NsdManager.ServiceInfoCallback ?: return
        try {
            manager.unregisterServiceInfoCallback(cb)
        } catch (_: Exception) {
            // Ignore unregister errors.
        }
    }

    private fun enqueueLegacyResolve(manager: NsdManager, serviceInfo: NsdServiceInfo) {
        synchronized(lock) {
            legacyResolveQueue.addLast(serviceInfo)
            if (!legacyResolving) {
                resolveNextLegacyLocked(manager)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveNextLegacyLocked(manager: NsdManager) {
        val next = legacyResolveQueue.removeFirstOrNull()
        if (next == null) {
            legacyResolving = false
            return
        }
        legacyResolving = true
        try {
            manager.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    synchronized(lock) { resolveNextLegacyLocked(manager) }
                }

                override fun onServiceResolved(resolved: NsdServiceInfo) {
                    val hostAddr = resolved.host
                    if (hostAddr != null) {
                        val tv = buildDiscoveredTv(resolved, hostAddr)
                        synchronized(lock) {
                            discoveredByService[resolved.serviceName] = tv
                            publishDiscoveredLocked()
                        }
                    }
                    synchronized(lock) { resolveNextLegacyLocked(manager) }
                }
            })
        } catch (_: Exception) {
            resolveNextLegacyLocked(manager)
        }
    }

    private fun buildDiscoveredTv(info: NsdServiceInfo, address: InetAddress): DiscoveredTv {
        val attrs = info.attributes
        val friendlyName = attrs["fn"]
            ?.let { String(it, StandardCharsets.UTF_8).trim() }
            ?.takeIf { it.isNotBlank() }
            ?: info.serviceName
        val btMac = attrs["bt"]
            ?.let { String(it, StandardCharsets.UTF_8).trim() }
            ?.takeIf { it.isNotBlank() }
        val resolvedPort = if (info.port > 0) info.port else DEFAULT_REMOTE_PORT
        return DiscoveredTv(
            name = friendlyName,
            host = address.hostAddress.orEmpty(),
            port = resolvedPort,
            serviceName = info.serviceName,
            bluetoothMac = btMac
        )
    }

    private fun selectPreferredAddress(addresses: List<InetAddress>): InetAddress? {
        return addresses.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?: addresses.firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
            ?: addresses.firstOrNull()
    }

    private fun publishDiscoveredLocked() {
        // Deduplicate by host address while preserving insertion order
        val byHost = LinkedHashMap<String, DiscoveredTv>()
        for (tv in discoveredByService.values) {
            if (tv.host.isNotBlank()) {
                byHost[tv.host] = tv
            }
        }
        _discoveredTvs.value = byHost.values.toList()
    }

    private fun acquireMulticastLock() {
        try {
            if (multicastLock == null) {
                multicastLock = wifiManager?.createMulticastLock(MULTICAST_LOCK_TAG)?.apply {
                    setReferenceCounted(false)
                }
            }
            if (multicastLock?.isHeld == false) {
                multicastLock?.acquire()
            }
        } catch (_: Exception) {
            // Safe no-op if Wi-Fi multicast lock unavailable.
        }
    }

    private fun releaseMulticastLock() {
        try {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        } catch (_: Exception) {
            // Ignore release errors.
        }
    }

    companion object {
        const val SERVICE_TYPE = "_androidtvremote2._tcp."
        private const val SERVICE_TYPE_PREFIX = "_androidtvremote2._tcp"
        private const val DEFAULT_REMOTE_PORT = 6466
        private const val MULTICAST_LOCK_TAG = "GoogleTvRemoteMdns"
    }
}
