package com.serhandemirel.googletvremote.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey

class PairingSecretTest {

    @Test
    fun toUnsignedMinimalBytes_stripsLeadingSignZeroByte() {
        // 0x80 in two's complement BigInteger.toByteArray() is [0x00, 0x80]
        val val128 = BigInteger.valueOf(128)
        assertEquals(2, val128.toByteArray().size)
        assertArrayEquals(byteArrayOf(0x80.toByte()), val128.toUnsignedMinimalBytes())

        // 0xFF88 -> [0x00, 0xFF, 0x88] -> stripped to [0xFF, 0x88]
        val highBit = BigInteger("FF88", 16)
        assertEquals(3, highBit.toByteArray().size)
        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0x88.toByte()), highBit.toUnsignedMinimalBytes())

        // Standard RSA public exponent 65537 (0x010001) has MSB=0 -> unchanged
        val exp = BigInteger.valueOf(65537)
        assertArrayEquals(byteArrayOf(0x01, 0x00, 0x01), exp.toUnsignedMinimalBytes())

        // Zero stays a single 0x00 byte
        assertArrayEquals(byteArrayOf(0x00), BigInteger.ZERO.toUnsignedMinimalBytes())
    }

    @Test
    fun compute_withRsaKeysAndLeadingZeroModulus_matchesSpecSha256() {
        val kpg = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
        val clientKey = kpg.generateKeyPair().public as RSAPublicKey
        val serverKey = kpg.generateKeyPair().public as RSAPublicKey

        // 2048-bit RSA moduli have bit 2047 set, so BigInteger.toByteArray() is 257 bytes with leading 0x00
        assertEquals(257, clientKey.modulus.toByteArray().size)
        assertEquals(0.toByte(), clientKey.modulus.toByteArray()[0])
        assertEquals(256, clientKey.modulus.toUnsignedMinimalBytes().size)

        val nonce = byteArrayOf(0x7F, 0x1C)
        val expectedDigest = MessageDigest.getInstance("SHA-256").apply {
            update(clientKey.modulus.toUnsignedMinimalBytes())
            update(clientKey.publicExponent.toUnsignedMinimalBytes())
            update(serverKey.modulus.toUnsignedMinimalBytes())
            update(serverKey.publicExponent.toUnsignedMinimalBytes())
            update(nonce)
        }.digest()

        val validPin = "%02X%02X%02X".format(
            expectedDigest[0].toInt() and 0xFF,
            nonce[0].toInt() and 0xFF,
            nonce[1].toInt() and 0xFF
        )

        // Exact uppercase PIN succeeds
        val result = PairingSecret.compute(clientKey, serverKey, validPin)
        assertTrue(result.isSuccess)
        assertArrayEquals(expectedDigest, result.getOrThrow())

        // Lowercase + whitespace PIN also succeeds after normalization
        val messyResult = PairingSecret.compute(clientKey, serverKey, "  ${validPin.lowercase()} \n")
        assertTrue(messyResult.isSuccess)
        assertArrayEquals(expectedDigest, messyResult.getOrThrow())

        // Wrong first byte (checksum mismatch) fails locally
        val badFirstByte = ((expectedDigest[0].toInt() and 0xFF) xor 0x01)
        val wrongChecksumPin = "%02X%02X%02X".format(
            badFirstByte,
            nonce[0].toInt() and 0xFF,
            nonce[1].toInt() and 0xFF
        )
        val wrongResult = PairingSecret.compute(clientKey, serverKey, wrongChecksumPin)
        assertTrue(wrongResult.isFailure)
    }

    @Test
    fun isValidPinFormat_validatesSixHexCharacters() {
        assertTrue(PairingSecret.isValidPinFormat("3A7F1C"))
        assertTrue(PairingSecret.isValidPinFormat(" 00ff9a "))
        assertFalse(PairingSecret.isValidPinFormat("12345"))
        assertFalse(PairingSecret.isValidPinFormat("1234567"))
        assertFalse(PairingSecret.isValidPinFormat("3A7G1C"))
        assertFalse(PairingSecret.isValidPinFormat(""))
    }
}
