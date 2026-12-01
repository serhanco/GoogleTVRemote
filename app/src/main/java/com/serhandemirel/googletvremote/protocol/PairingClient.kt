package com.serhandemirel.googletvremote.protocol

import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.cert.X509Certificate
import javax.net.ssl.SSLSocket

sealed interface PairingState {
    data object Idle : PairingState
    data class Connecting(val host: String, val port: Int) : PairingState
    data class WaitingForPin(val host: String, val tvName: String) : PairingState
    data object Verifying : PairingState
    data class Paired(val host: String, val tvName: String) : PairingState
    data class Error(
        val message: String,
        val isInvalidPin: Boolean = false,
        val canRetryPin: Boolean = false
    ) : PairingState
}

/**
 * Handles the Android TV Remote Protocol v2 pairing handshake over TLS on TCP port 6467.
 */
class PairingClient(
    private val certificateManager: CertificateManager,
    private val clientName: String = Build.MODEL?.takeIf { it.isNotBlank() } ?: "GoogleTvRemote"
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<PairingState>(PairingState.Idle)
    val state: StateFlow<PairingState> = _state.asStateFlow()

    private var pairingJob: Job? = null

    @Volatile
    private var activeSocket: SSLSocket? = null

    @Volatile
    private var activeClientCert: X509Certificate? = null

    @Volatile
    private var activeServerCert: X509Certificate? = null

    @Volatile
    private var secretChannel: Channel<ByteArray>? = null

    /**
     * Initiates a pairing session with the TV at [host]:[port].
     * Transitions [state] through [PairingState.Connecting] -> [PairingState.WaitingForPin].
     */
    fun startPairing(
        host: String,
        port: Int = DEFAULT_PAIRING_PORT,
        tvName: String = host
    ) {
        cancelActiveSession()
        val channel = Channel<ByteArray>(capacity = 1)
        secretChannel = channel

        pairingJob = scope.launch {
            _state.value = PairingState.Connecting(host, port)
            var sslSocket: SSLSocket? = null
            try {
                val sslContext = certificateManager.createSslContext()
                val rawSocket = Socket().apply {
                    connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
                }
                sslSocket = (sslContext.socketFactory.createSocket(
                    rawSocket,
                    host,
                    port,
                    true
                ) as SSLSocket).apply {
                    soTimeout = HANDSHAKE_READ_TIMEOUT_MS
                    startHandshake()
                }
                activeSocket = sslSocket

                val clientCert = certificateManager.getOrCreateClientCertificate()
                val serverCert = certificateManager.extractPeerCertificate(sslSocket)
                activeClientCert = clientCert
                activeServerCert = serverCert

                val output = sslSocket.outputStream
                val input = sslSocket.inputStream

                // 1 & 2. PairingRequest -> PairingRequestAck
                writeVarintDelimited(
                    output,
                    PairingMessage(
                        protocolVersion = PROTOCOL_VERSION,
                        status = PairingStatus.STATUS_OK,
                        pairingRequest = PairingRequest(
                            serviceName = SERVICE_NAME,
                            clientName = clientName
                        )
                    ).encode()
                )
                val requestAck = PairingMessage.decode(readVarintDelimited(input))
                ensureOk(requestAck, "Pairing request rejected")
                val resolvedName = requestAck.pairingRequestAck?.serverName
                    ?.takeIf { it.isNotBlank() }
                    ?: tvName

                // 3 & 4. PairingOption -> TV PairingOption
                val hexEncoding = PairingEncoding(
                    type = PairingEncodingType.ENCODING_TYPE_HEXADECIMAL,
                    symbolLength = PIN_LENGTH
                )
                writeVarintDelimited(
                    output,
                    PairingMessage(
                        protocolVersion = PROTOCOL_VERSION,
                        status = PairingStatus.STATUS_OK,
                        pairingOption = PairingOption(
                            inputEncodings = listOf(hexEncoding),
                            preferredRole = PairingRoleType.ROLE_TYPE_INPUT
                        )
                    ).encode()
                )
                val tvOption = PairingMessage.decode(readVarintDelimited(input))
                ensureOk(tvOption, "Pairing options rejected")

                // 5 & 6. PairingConfiguration -> PairingConfigurationAck (TV now shows 6-char hex PIN)
                writeVarintDelimited(
                    output,
                    PairingMessage(
                        protocolVersion = PROTOCOL_VERSION,
                        status = PairingStatus.STATUS_OK,
                        pairingConfiguration = PairingConfiguration(
                            encoding = hexEncoding,
                            clientRole = PairingRoleType.ROLE_TYPE_INPUT
                        )
                    ).encode()
                )
                val configAck = PairingMessage.decode(readVarintDelimited(input))
                ensureOk(configAck, "Pairing configuration rejected")

                // Wait for user PIN input (TV keeps socket open ~60s)
                _state.value = PairingState.WaitingForPin(host = host, tvName = resolvedName)
                val digest = withTimeout(PIN_WAIT_TIMEOUT_MS) {
                    channel.receive()
                }

                // 7 & 8. PairingSecret -> PairingSecretAck
                _state.value = PairingState.Verifying
                sslSocket.soTimeout = HANDSHAKE_READ_TIMEOUT_MS
                writeVarintDelimited(
                    output,
                    PairingMessage(
                        protocolVersion = PROTOCOL_VERSION,
                        status = PairingStatus.STATUS_OK,
                        pairingSecret = PairingSecretMessage(secret = digest)
                    ).encode()
                )
                val secretAck = PairingMessage.decode(readVarintDelimited(input))
                when (secretAck.status) {
                    PairingStatus.STATUS_OK -> {
                        _state.value = PairingState.Paired(host = host, tvName = resolvedName)
                    }
                    PairingStatus.STATUS_BAD_SECRET -> {
                        _state.value = PairingState.Error(
                            message = "Incorrect PIN rejected by TV. Please try pairing again.",
                            isInvalidPin = true,
                            canRetryPin = false
                        )
                    }
                    else -> {
                        _state.value = PairingState.Error(
                            message = "Pairing failed (${secretAck.status.name})"
                        )
                    }
                }
            } catch (_: TimeoutCancellationException) {
                _state.value = PairingState.Error(
                    message = "Pairing timed out waiting for PIN. Please try again."
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _state.value = PairingState.Error(
                    message = e.message ?: "Unable to connect to TV for pairing"
                )
            } finally {
                closeSocketQuietly(sslSocket)
                if (activeSocket === sslSocket) activeSocket = null
                channel.close()
                if (secretChannel === channel) {
                    activeClientCert = null
                    activeServerCert = null
                    secretChannel = null
                }
            }
        }
    }

    /**
     * Validates [pinHex] locally via SHA-256 first-byte checksum before transmitting to the TV.
     * If the local checksum fails, [state] emits an [PairingState.Error] with `canRetryPin = true`
     * while keeping the TLS pairing socket open so the user can immediately correct a typo.
     */
    fun submitPin(pinHex: String): Result<Unit> {
        val clientCert = activeClientCert
        val serverCert = activeServerCert
        val channel = secretChannel
        if (clientCert == null || serverCert == null || channel == null) {
            val err = IllegalStateException("No active pairing session waiting for PIN")
            _state.value = PairingState.Error(err.message ?: "Pairing session expired")
            return Result.failure(err)
        }

        val secretResult = PairingSecret.compute(clientCert, serverCert, pinHex)
        return secretResult.fold(
            onSuccess = { digest ->
                val offered = channel.trySend(digest).isSuccess
                if (offered) {
                    Result.success(Unit)
                } else {
                    val err = IllegalStateException("Pairing session is no longer accepting a PIN")
                    _state.value = PairingState.Error(err.message ?: "Pairing session closed")
                    Result.failure(err)
                }
            },
            onFailure = { error ->
                _state.value = PairingState.Error(
                    message = error.message ?: "Invalid PIN — check the code on your TV",
                    isInvalidPin = true,
                    canRetryPin = true
                )
                Result.failure(error)
            }
        )
    }

    /**
     * Cancels any ongoing pairing session and resets [state] to [PairingState.Idle].
     */
    fun cancel() {
        cancelActiveSession()
        _state.value = PairingState.Idle
    }

    /**
     * Releases all resources permanently.
     */
    fun close() {
        cancelActiveSession()
        scope.cancel()
    }

    private fun cancelActiveSession() {
        pairingJob?.cancel()
        pairingJob = null
        secretChannel?.close()
        secretChannel = null
        closeSocketQuietly(activeSocket)
        activeSocket = null
        activeClientCert = null
        activeServerCert = null
    }

    private fun ensureOk(message: PairingMessage, fallbackError: String) {
        if (message.status != PairingStatus.STATUS_OK) {
            throw IOException("$fallbackError (${message.status.name})")
        }
    }

    private fun closeSocketQuietly(socket: Socket?) {
        try {
            socket?.close()
        } catch (_: Exception) {
            // Ignore close errors.
        }
    }

    companion object {
        const val DEFAULT_PAIRING_PORT = 6467
        private const val PROTOCOL_VERSION = 2
        private const val SERVICE_NAME = "androidtvremote2"
        private const val PIN_LENGTH = 6
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val HANDSHAKE_READ_TIMEOUT_MS = 10_000
        private const val PIN_WAIT_TIMEOUT_MS = 60_000L
    }
}
