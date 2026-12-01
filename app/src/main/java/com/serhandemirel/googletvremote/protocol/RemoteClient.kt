package com.serhandemirel.googletvremote.protocol

import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.EOFException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    NEEDS_PAIRING,
    ERROR
}

data class RemoteState(
    val status: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val host: String? = null,
    val port: Int = RemoteClient.DEFAULT_REMOTE_PORT,
    val tvName: String? = null,
    val isPoweredOn: Boolean = true,
    val volumeLevel: Int = 0,
    val volumeMax: Int = 0,
    val isMuted: Boolean = false,
    val currentApp: String? = null,
    val currentAppLabel: String? = null,
    val imeVisible: Boolean = false,
    val imeText: String = "",
    val reconnectAttempt: Int = 0,
    val errorMessage: String? = null
) {
    val isConnected: Boolean
        get() = status == ConnectionStatus.CONNECTED
}

/**
 * Manages the Android TV Remote Protocol v2 remote control session on TCP port 6466 over mTLS.
 * Handles handshake (`RemoteConfigure` code1=622, `RemoteSetActive`), automatic ping/pong
 * keepalive, watchdog timeout, live volume/power/app/IME state, and exponential backoff reconnect.
 */
class RemoteClient(
    private val certificateManager: CertificateManager,
    private val packageName: String = "com.serhandemirel.googletvremote",
    private val appVersion: String = "1.0.0"
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()
    private val sessionLock = Any()

    private val _state = MutableStateFlow(RemoteState())
    val state: StateFlow<RemoteState> = _state.asStateFlow()

    private val sessionSeq = AtomicLong(0L)
    private var sessionJob: Job? = null
    private val shouldReconnect = AtomicBoolean(false)

    @Volatile
    private var activeSocket: SSLSocket? = null

    @Volatile
    private var activeOutput: OutputStream? = null

    @Volatile
    private var activeSocketSessionId: Long = 0L

    @Volatile
    private var targetHost: String? = null

    @Volatile
    private var targetPort: Int = DEFAULT_REMOTE_PORT

    @Volatile
    private var targetName: String? = null

    private val lastActivityMs = AtomicLong(0L)
    private val imeCounter = AtomicInteger(0)
    private val fieldCounter = AtomicInteger(0)

    @Volatile
    private var currentImeText: String = ""

    /**
     * Connects to a paired Google TV at [host]:[port] and maintains the session with auto-reconnect.
     * No-ops if already connected or actively connecting to the same [host]:[port].
     */
    fun connect(
        host: String,
        port: Int = DEFAULT_REMOTE_PORT,
        tvName: String = host
    ) {
        synchronized(sessionLock) {
            val current = _state.value
            val sameTarget = targetHost == host && targetPort == port
            val alreadyActive = sessionJob?.isActive == true &&
                (current.status == ConnectionStatus.CONNECTED || current.status == ConnectionStatus.CONNECTING)
            if (sameTarget && alreadyActive) {
                if (tvName != targetName) {
                    targetName = tvName
                    _state.update { it.copy(tvName = tvName) }
                }
                return
            }
            startFreshSessionLocked(host, port, tvName)
        }
    }

    /**
     * Immediately retries connecting to the last target TV without waiting for backoff delay.
     * No-ops if already connected to that TV with an open socket.
     */
    fun reconnectNow() {
        synchronized(sessionLock) {
            val host = targetHost ?: return
            val name = targetName ?: host
            val socket = activeSocket
            if (_state.value.status == ConnectionStatus.CONNECTED &&
                socket != null &&
                !socket.isClosed &&
                sessionJob?.isActive == true
            ) {
                return
            }
            startFreshSessionLocked(host, targetPort, name)
        }
    }

    /**
     * Cleanly disconnects and disables automatic reconnection.
     */
    fun disconnect() {
        synchronized(sessionLock) {
            sessionSeq.incrementAndGet()
            shouldReconnect.set(false)
            stopSessionOnlyLocked()
            _state.update {
                it.copy(
                    status = ConnectionStatus.DISCONNECTED,
                    reconnectAttempt = 0,
                    errorMessage = null
                )
            }
        }
    }

    /**
     * Sends a key event with [direction] (defaults to [RemoteDirection.SHORT]).
     */
    fun sendKey(
        keyCode: RemoteKeyCode,
        direction: RemoteDirection = RemoteDirection.SHORT
    ) {
        sendAsync(
            RemoteMessage(
                remoteKeyInject = RemoteKeyInject(
                    keyCode = keyCode,
                    direction = direction
                )
            )
        )
    }

    fun sendLongPressStart(keyCode: RemoteKeyCode) {
        sendKey(keyCode, RemoteDirection.START_LONG)
    }

    fun sendLongPressEnd(keyCode: RemoteKeyCode) {
        sendKey(keyCode, RemoteDirection.END_LONG)
    }

    /**
     * Injects [text] into the TV's currently focused IME text field via `RemoteImeBatchEdit`.
     */
    fun sendText(text: String) {
        val previousLen = currentImeText.length
        currentImeText = text
        _state.update { it.copy(imeText = text) }

        sendAsync(
            RemoteMessage(
                remoteImeBatchEdit = RemoteImeBatchEdit(
                    imeCounter = imeCounter.get(),
                    fieldCounter = fieldCounter.get(),
                    editInfo = listOf(
                        RemoteEditInfo(
                            insert = 0,
                            textFieldStatus = RemoteImeObject(
                                start = 0,
                                end = previousLen,
                                value = text
                            )
                        )
                    )
                )
            )
        )
    }

    /**
     * Clears the TV's currently focused IME text field.
     */
    fun clearText() {
        sendText("")
    }

    /**
     * Launches an app on the TV using an App Link or `market://launch?id=<package>` URI.
     */
    fun launchApp(appLinkUri: String) {
        if (appLinkUri.isBlank()) return
        sendAsync(
            RemoteMessage(
                remoteAppLinkLaunchRequest = RemoteAppLinkLaunchRequest(appLink = appLinkUri)
            )
        )
    }

    /**
     * Permanently shuts down the client and its coroutine scope.
     */
    fun close() {
        disconnect()
        scope.cancel()
    }

    private fun startFreshSessionLocked(host: String, port: Int, tvName: String) {
        val mySessionId = sessionSeq.incrementAndGet()
        stopSessionOnlyLocked()
        targetHost = host
        targetPort = port
        targetName = tvName
        shouldReconnect.set(true)

        _state.value = RemoteState(
            status = ConnectionStatus.CONNECTING,
            host = host,
            port = port,
            tvName = tvName
        )

        sessionJob = scope.launch {
            runReconnectLoop(mySessionId, host, port, tvName)
        }
    }

    private fun isCurrentSession(mySessionId: Long): Boolean =
        sessionSeq.get() == mySessionId && shouldReconnect.get()

    private inline fun updateStateIfCurrent(
        mySessionId: Long,
        crossinline transform: (RemoteState) -> RemoteState
    ) {
        if (sessionSeq.get() != mySessionId) return
        _state.update { current ->
            if (sessionSeq.get() == mySessionId) transform(current) else current
        }
    }

    private suspend fun runReconnectLoop(
        mySessionId: Long,
        host: String,
        port: Int,
        tvName: String
    ) {
        var attempt = 0
        while (currentCoroutineContext().isActive && isCurrentSession(mySessionId)) {
            if (attempt > 0) {
                val backoffMs = (1000L shl (attempt - 1).coerceAtMost(3)).coerceAtMost(MAX_BACKOFF_MS)
                updateStateIfCurrent(mySessionId) {
                    it.copy(
                        status = ConnectionStatus.RECONNECTING,
                        reconnectAttempt = attempt
                    )
                }
                delay(backoffMs)
                if (!isCurrentSession(mySessionId)) break
            }

            val outcome = runSingleSession(mySessionId, host, port, tvName)
            if (!isCurrentSession(mySessionId)) break

            when (outcome) {
                SessionOutcome.NEEDS_PAIRING -> {
                    shouldReconnect.set(false)
                    updateStateIfCurrent(mySessionId) {
                        it.copy(
                            status = ConnectionStatus.NEEDS_PAIRING,
                            reconnectAttempt = 0,
                            errorMessage = "TV rejected certificate — pairing required"
                        )
                    }
                    break
                }
                SessionOutcome.CANCELLED -> break
                SessionOutcome.WAS_CONNECTED -> {
                    attempt = 1
                }
                SessionOutcome.CONNECT_FAILED -> {
                    attempt++
                }
            }
        }
    }

    private enum class SessionOutcome {
        WAS_CONNECTED,
        CONNECT_FAILED,
        NEEDS_PAIRING,
        CANCELLED
    }

    private suspend fun runSingleSession(
        mySessionId: Long,
        host: String,
        port: Int,
        tvName: String
    ): SessionOutcome {
        var sslSocket: SSLSocket? = null
        var watchdogJob: Job? = null
        var handshakeCompleted = false
        var everConnected = false

        try {
            if (!isCurrentSession(mySessionId)) return SessionOutcome.CANCELLED

            val sslContext = certificateManager.createSslContext()
            val rawSocket = Socket().apply {
                connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
                keepAlive = true
                tcpNoDelay = true
            }
            sslSocket = (sslContext.socketFactory.createSocket(
                rawSocket,
                host,
                port,
                true
            ) as SSLSocket).apply {
                soTimeout = READ_TIMEOUT_MS
                startHandshake()
            }

            if (!isCurrentSession(mySessionId)) {
                closeSocketQuietly(sslSocket)
                return SessionOutcome.CANCELLED
            }

            activeSocket = sslSocket
            activeOutput = sslSocket.outputStream
            activeSocketSessionId = mySessionId
            lastActivityMs.set(System.currentTimeMillis())

            val input = sslSocket.inputStream

            // Generous 60s watchdog resets on any incoming message OR successful outgoing write.
            watchdogJob = scope.launch {
                while (isActive && isCurrentSession(mySessionId)) {
                    delay(WATCHDOG_INTERVAL_MS)
                    val elapsed = System.currentTimeMillis() - lastActivityMs.get()
                    if (elapsed > WATCHDOG_TIMEOUT_MS) {
                        closeSocketQuietly(sslSocket)
                        break
                    }
                }
            }

            while (currentCoroutineContext().isActive && isCurrentSession(mySessionId)) {
                val frame = readVarintDelimited(input)
                if (!isCurrentSession(mySessionId)) return SessionOutcome.CANCELLED

                lastActivityMs.set(System.currentTimeMillis())
                val msg = RemoteMessage.decode(frame)

                msg.remotePingRequest?.let { ping ->
                    writeMessage(
                        RemoteMessage(
                            remotePingResponse = RemotePingResponse(val1 = ping.val1)
                        ),
                        expectedSessionId = mySessionId
                    )
                }

                msg.remoteConfigure?.let { tvConfig ->
                    handshakeCompleted = true
                    val negotiatedCode = if (tvConfig.code1 != 0) {
                        val masked = CAPABILITY_BITMASK and tvConfig.code1
                        if (masked != 0) masked else CAPABILITY_BITMASK
                    } else {
                        CAPABILITY_BITMASK
                    }
                    writeMessage(
                        RemoteMessage(
                            remoteConfigure = RemoteConfigure(
                                code1 = negotiatedCode,
                                deviceInfo = RemoteDeviceInfo(
                                    model = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android",
                                    vendor = Build.MANUFACTURER?.takeIf { it.isNotBlank() } ?: "Android",
                                    unknown1 = 1,
                                    unknown2 = "1",
                                    packageName = packageName,
                                    appVersion = appVersion
                                )
                            )
                        ),
                        expectedSessionId = mySessionId
                    )
                    if (!everConnected) {
                        everConnected = true
                        updateStateIfCurrent(mySessionId) {
                            it.copy(
                                status = ConnectionStatus.CONNECTED,
                                host = host,
                                port = port,
                                tvName = tvName,
                                reconnectAttempt = 0,
                                errorMessage = null
                            )
                        }
                    }
                }

                msg.remoteSetActive?.let {
                    handshakeCompleted = true
                    writeMessage(
                        RemoteMessage(
                            remoteSetActive = RemoteSetActive(active = CAPABILITY_BITMASK)
                        ),
                        expectedSessionId = mySessionId
                    )
                    everConnected = true
                    updateStateIfCurrent(mySessionId) {
                        it.copy(
                            status = ConnectionStatus.CONNECTED,
                            host = host,
                            port = port,
                            tvName = tvName,
                            reconnectAttempt = 0,
                            errorMessage = null
                        )
                    }
                }

                msg.remoteStart?.let { start ->
                    handshakeCompleted = true
                    everConnected = true
                    updateStateIfCurrent(mySessionId) {
                        it.copy(
                            status = ConnectionStatus.CONNECTED,
                            host = host,
                            port = port,
                            tvName = tvName,
                            isPoweredOn = start.started,
                            reconnectAttempt = 0,
                            errorMessage = null
                        )
                    }
                }

                msg.remoteSetVolumeLevel?.let { vol ->
                    updateStateIfCurrent(mySessionId) {
                        it.copy(
                            volumeLevel = vol.volumeLevel,
                            volumeMax = vol.volumeMax,
                            isMuted = vol.volumeMuted
                        )
                    }
                }

                msg.remoteImeKeyInject?.let { ime ->
                    ime.appInfo?.let { info ->
                        imeCounter.set(info.counter)
                        updateStateIfCurrent(mySessionId) {
                            it.copy(
                                currentApp = info.appPackage.takeIf { pkg -> pkg.isNotBlank() } ?: it.currentApp,
                                currentAppLabel = info.label.takeIf { lbl -> lbl.isNotBlank() } ?: it.currentAppLabel
                            )
                        }
                    }
                    ime.textFieldStatus?.let { tf ->
                        fieldCounter.set(tf.counterField)
                        currentImeText = tf.value
                        updateStateIfCurrent(mySessionId) { it.copy(imeText = tf.value) }
                    }
                }

                msg.remoteImeShowRequest?.remoteTextFieldStatus?.let { tf ->
                    fieldCounter.set(tf.counterField)
                    currentImeText = tf.value
                    updateStateIfCurrent(mySessionId) {
                        it.copy(
                            imeVisible = true,
                            imeText = tf.value
                        )
                    }
                }
            }
            return SessionOutcome.CANCELLED
        } catch (_: SSLHandshakeException) {
            return if (isCurrentSession(mySessionId)) SessionOutcome.NEEDS_PAIRING else SessionOutcome.CANCELLED
        } catch (_: EOFException) {
            if (!isCurrentSession(mySessionId)) return SessionOutcome.CANCELLED
            return if (!handshakeCompleted && !everConnected) {
                SessionOutcome.NEEDS_PAIRING
            } else if (everConnected) {
                SessionOutcome.WAS_CONNECTED
            } else {
                SessionOutcome.CONNECT_FAILED
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            if (!isCurrentSession(mySessionId)) return SessionOutcome.CANCELLED
            updateStateIfCurrent(mySessionId) { it.copy(errorMessage = e.message) }
            return if (everConnected) SessionOutcome.WAS_CONNECTED else SessionOutcome.CONNECT_FAILED
        } finally {
            watchdogJob?.cancel()
            closeSocketQuietly(sslSocket)
            if (activeSocket === sslSocket) {
                activeOutput = null
                activeSocket = null
                activeSocketSessionId = 0L
            }
        }
    }

    private fun sendAsync(message: RemoteMessage) {
        scope.launch {
            try {
                writeMessage(message)
            } catch (_: Exception) {
                // Socket error will be caught by the read loop and trigger reconnect.
            }
        }
    }

    private suspend fun writeMessage(
        message: RemoteMessage,
        expectedSessionId: Long? = null
    ) {
        val output = activeOutput ?: return
        val sessionId = activeSocketSessionId
        if (expectedSessionId != null && sessionId != expectedSessionId) return
        val bytes = message.encode()
        writeMutex.withLock {
            writeVarintDelimited(output, bytes)
        }
        lastActivityMs.set(System.currentTimeMillis())
        if (sessionId != 0L && sessionSeq.get() == sessionId && _state.value.status == ConnectionStatus.RECONNECTING) {
            updateStateIfCurrent(sessionId) {
                it.copy(
                    status = ConnectionStatus.CONNECTED,
                    reconnectAttempt = 0,
                    errorMessage = null
                )
            }
        }
    }

    private fun stopSessionOnlyLocked() {
        sessionJob?.cancel()
        sessionJob = null
        activeOutput = null
        activeSocketSessionId = 0L
        closeSocketQuietly(activeSocket)
        activeSocket = null
    }

    private fun closeSocketQuietly(socket: Socket?) {
        try {
            socket?.close()
        } catch (_: Exception) {
            // Ignore close errors.
        }
    }

    companion object {
        const val DEFAULT_REMOTE_PORT = 6466
        const val CAPABILITY_BITMASK = 622
        private const val CONNECT_TIMEOUT_MS = 6_000
        private const val READ_TIMEOUT_MS = 65_000
        private const val WATCHDOG_INTERVAL_MS = 5_000L
        private const val WATCHDOG_TIMEOUT_MS = 60_000L
        private const val MAX_BACKOFF_MS = 10_000L
    }
}
