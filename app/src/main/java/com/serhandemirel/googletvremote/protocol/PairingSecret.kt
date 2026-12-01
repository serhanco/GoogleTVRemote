package com.serhandemirel.googletvremote.protocol

import java.math.BigInteger
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey

/**
 * Converts a non-negative [BigInteger] to minimal unsigned big-endian bytes by stripping
 * any leading `0x00` sign-extension bytes emitted by [BigInteger.toByteArray].
 */
fun BigInteger.toUnsignedMinimalBytes(): ByteArray {
    val raw = this.toByteArray()
    var start = 0
    while (start < raw.size - 1 && raw[start] == 0.toByte()) {
        start++
    }
    return if (start == 0) raw else raw.copyOfRange(start, raw.size)
}

/**
 * Computes and validates the Android TV Remote Protocol v2 SHA-256 pairing secret.
 */
object PairingSecret {

    private val HEX_PIN_REGEX = Regex("^[0-9A-F]{6}$")

    fun normalizePin(pinHex: String): String = pinHex.trim().uppercase()

    fun isValidPinFormat(pinHex: String): Boolean = HEX_PIN_REGEX.matches(normalizePin(pinHex))

    /**
     * Computes the 32-byte SHA-256 pairing secret from client & server X.509 certificates and the
     * 6-character hex PIN displayed on the TV, validating `digest[0] == codeBytes[0]`.
     */
    fun compute(
        clientCert: X509Certificate,
        serverCert: X509Certificate,
        pinHex: String
    ): Result<ByteArray> {
        val clientKey = clientCert.publicKey as? RSAPublicKey
            ?: return Result.failure(IllegalArgumentException("Client certificate must use an RSA public key"))
        val serverKey = serverCert.publicKey as? RSAPublicKey
            ?: return Result.failure(IllegalArgumentException("Server certificate must use an RSA public key"))
        return compute(clientKey, serverKey, pinHex)
    }

    /**
     * Computes the 32-byte SHA-256 pairing secret directly from RSA public keys and the 6-char hex PIN.
     */
    fun compute(
        clientKey: RSAPublicKey,
        serverKey: RSAPublicKey,
        pinHex: String
    ): Result<ByteArray> {
        val cleanPin = normalizePin(pinHex)
        if (!HEX_PIN_REGEX.matches(cleanPin)) {
            return Result.failure(IllegalArgumentException("PIN must be 6 hexadecimal characters"))
        }

        val codeBytes = ByteArray(3) { i ->
            cleanPin.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        val expectedChecksum = codeBytes[0]
        val nonce = codeBytes.copyOfRange(1, 3)

        val digest = computeDigest(clientKey, serverKey, nonce)
        if (digest[0] != expectedChecksum) {
            return Result.failure(IllegalArgumentException("PIN checksum mismatch — check the code on your TV"))
        }
        return Result.success(digest)
    }

    /**
     * Computes the raw SHA-256 digest over:
     * 1. client modulus (unsigned minimal big-endian)
     * 2. client public exponent (unsigned minimal big-endian)
     * 3. server modulus (unsigned minimal big-endian)
     * 4. server public exponent (unsigned minimal big-endian)
     * 5. 2-byte nonce (`codeBytes[1..2]`)
     */
    internal fun computeDigest(
        clientKey: RSAPublicKey,
        serverKey: RSAPublicKey,
        nonce: ByteArray
    ): ByteArray {
        require(nonce.size == 2) { "Nonce must be exactly 2 bytes" }
        return MessageDigest.getInstance("SHA-256").apply {
            update(clientKey.modulus.toUnsignedMinimalBytes())
            update(clientKey.publicExponent.toUnsignedMinimalBytes())
            update(serverKey.modulus.toUnsignedMinimalBytes())
            update(serverKey.publicExponent.toUnsignedMinimalBytes())
            update(nonce)
        }.digest()
    }
}
