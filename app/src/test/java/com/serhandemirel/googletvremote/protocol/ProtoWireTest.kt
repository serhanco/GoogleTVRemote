package com.serhandemirel.googletvremote.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException

class ProtoWireTest {

    @Test
    fun varintDelimited_roundTripsSingleAndMultiByteLengths() {
        val payloads = listOf(
            ByteArray(0),
            byteArrayOf(0x08, 0x02),
            ByteArray(127) { it.toByte() },
            ByteArray(128) { (it * 3).toByte() },
            ByteArray(300) { (it xor 0x5A).toByte() },
            ByteArray(16_400) { (it and 0xFF).toByte() }
        )

        val out = ByteArrayOutputStream()
        payloads.forEach { writeVarintDelimited(out, it) }

        val input = ByteArrayInputStream(out.toByteArray())
        for (expected in payloads) {
            val actual = readVarintDelimited(input)
            assertArrayEquals(expected, actual)
        }
    }

    @Test(expected = EOFException::class)
    fun varintDelimited_emptyStreamThrowsEof() {
        readVarintDelimited(ByteArrayInputStream(ByteArray(0)))
    }

    @Test(expected = EOFException::class)
    fun varintDelimited_truncatedPayloadThrowsEof() {
        // Claims length 10, only 3 bytes follow
        val bytes = byteArrayOf(10, 1, 2, 3)
        readVarintDelimited(ByteArrayInputStream(bytes))
    }

    @Test(expected = IOException::class)
    fun varintDelimited_exceedingMaxSizeThrowsIoException() {
        val out = ByteArrayOutputStream()
        writeVarintDelimited(out, ByteArray(100))
        readVarintDelimited(ByteArrayInputStream(out.toByteArray()), maxSize = 50)
    }

    @Test
    fun protoWriterAndReader_skipUnknownFieldsAndSupportUtf8() {
        val encoded = ProtoWriter().apply {
            writeString(1, "Dijitsu Google TV ğüşıöç")
            writeSignedInt32(2, -42)
            writeBool(3, true)
            writeBytes(4, byteArrayOf(0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte()))
            writeVarintLong(99, 1234567890123L)
        }.toByteArray()

        val reader = ProtoReader(encoded)
        var str = ""
        var num = 0
        var flag = false
        var raw = ByteArray(0)

        while (reader.hasRemaining()) {
            val tag = reader.readTag()
            when (ProtoReader.fieldNumber(tag)) {
                1 -> str = reader.readString()
                2 -> num = reader.readInt()
                3 -> flag = reader.readBool()
                4 -> raw = reader.readBytes()
                else -> reader.skipField(ProtoReader.wireType(tag))
            }
        }

        assertEquals("Dijitsu Google TV ğüşıöç", str)
        assertEquals(-42, num)
        assertTrue(flag)
        assertArrayEquals(byteArrayOf(0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte()), raw)
    }

    @Test
    fun pairingMessage_fullHandshakeMessagesRoundTrip() {
        val req = PairingMessage(
            protocolVersion = 2,
            status = PairingStatus.STATUS_OK,
            pairingRequest = PairingRequest(
                serviceName = "androidtvremote2",
                clientName = "Poco X6 Pro"
            )
        )
        assertEquals(req, PairingMessage.decode(req.encode()))

        val reqAck = PairingMessage(
            protocolVersion = 2,
            status = PairingStatus.STATUS_OK,
            pairingRequestAck = PairingRequestAck(serverName = "Dijitsu Google TV")
        )
        assertEquals(reqAck, PairingMessage.decode(reqAck.encode()))

        val hexEncoding = PairingEncoding(
            type = PairingEncodingType.ENCODING_TYPE_HEXADECIMAL,
            symbolLength = 6
        )
        val option = PairingMessage(
            protocolVersion = 2,
            status = PairingStatus.STATUS_OK,
            pairingOption = PairingOption(
                inputEncodings = listOf(hexEncoding),
                outputEncodings = listOf(hexEncoding),
                preferredRole = PairingRoleType.ROLE_TYPE_INPUT
            )
        )
        assertEquals(option, PairingMessage.decode(option.encode()))

        val config = PairingMessage(
            protocolVersion = 2,
            status = PairingStatus.STATUS_OK,
            pairingConfiguration = PairingConfiguration(
                encoding = hexEncoding,
                clientRole = PairingRoleType.ROLE_TYPE_INPUT
            )
        )
        assertEquals(config, PairingMessage.decode(config.encode()))

        // Empty submessage presence MUST survive round-trip
        val configAck = PairingMessage(
            protocolVersion = 2,
            status = PairingStatus.STATUS_OK,
            pairingConfigurationAck = PairingConfigurationAck
        )
        val decodedConfigAck = PairingMessage.decode(configAck.encode())
        assertEquals(PairingStatus.STATUS_OK, decodedConfigAck.status)
        assertNotNull(decodedConfigAck.pairingConfigurationAck)

        val secretBytes = ByteArray(32) { it.toByte() }
        val secretMsg = PairingMessage(
            protocolVersion = 2,
            status = PairingStatus.STATUS_OK,
            pairingSecret = PairingSecretMessage(secretBytes)
        )
        assertEquals(secretMsg, PairingMessage.decode(secretMsg.encode()))

        val badSecretAck = PairingMessage(
            protocolVersion = 2,
            status = PairingStatus.STATUS_BAD_SECRET,
            pairingSecretAck = PairingSecretAck(secretBytes)
        )
        assertEquals(badSecretAck, PairingMessage.decode(badSecretAck.encode()))
    }

    @Test
    fun remoteMessage_allCoreMessagesRoundTrip() {
        val configure = RemoteMessage(
            remoteConfigure = RemoteConfigure(
                code1 = RemoteClient.CAPABILITY_BITMASK,
                deviceInfo = RemoteDeviceInfo(
                    model = "2311DRK48G",
                    vendor = "Xiaomi",
                    unknown1 = 1,
                    unknown2 = "1",
                    packageName = "com.serhandemirel.googletvremote",
                    appVersion = "1.0.0"
                )
            )
        )
        assertEquals(configure, RemoteMessage.decode(configure.encode()))

        val setActive = RemoteMessage(remoteSetActive = RemoteSetActive(622))
        assertEquals(setActive, RemoteMessage.decode(setActive.encode()))

        val pingReq = RemoteMessage(remotePingRequest = RemotePingRequest(val1 = 42, val2 = 7))
        assertEquals(pingReq, RemoteMessage.decode(pingReq.encode()))

        // Ping response with val1 = 0 must still preserve submessage presence
        val pingRespZero = RemoteMessage(remotePingResponse = RemotePingResponse(val1 = 0))
        val decodedPingZero = RemoteMessage.decode(pingRespZero.encode())
        assertNotNull(decodedPingZero.remotePingResponse)
        assertEquals(0, decodedPingZero.remotePingResponse?.val1)

        val startFalse = RemoteMessage(remoteStart = RemoteStart(started = false))
        val decodedStartFalse = RemoteMessage.decode(startFalse.encode())
        assertNotNull(decodedStartFalse.remoteStart)
        assertFalse(decodedStartFalse.remoteStart!!.started)

        val startTrue = RemoteMessage(remoteStart = RemoteStart(started = true))
        assertTrue(RemoteMessage.decode(startTrue.encode()).remoteStart!!.started)

        val volume = RemoteMessage(
            remoteSetVolumeLevel = RemoteSetVolumeLevel(
                playerModel = "Dijitsu TV",
                volumeMax = 100,
                volumeLevel = 24,
                volumeMuted = true
            )
        )
        assertEquals(volume, RemoteMessage.decode(volume.encode()))

        val imeKeyInject = RemoteMessage(
            remoteImeKeyInject = RemoteImeKeyInject(
                appInfo = RemoteAppInfo(
                    counter = 3,
                    label = "YouTube",
                    appPackage = "com.google.android.youtube.tv"
                ),
                textFieldStatus = RemoteTextFieldStatus(
                    counterField = 5,
                    value = "hababam",
                    start = 0,
                    end = 7,
                    label = "Search"
                )
            )
        )
        assertEquals(imeKeyInject, RemoteMessage.decode(imeKeyInject.encode()))

        val batchEdit = RemoteMessage(
            remoteImeBatchEdit = RemoteImeBatchEdit(
                imeCounter = 3,
                fieldCounter = 5,
                editInfo = listOf(
                    RemoteEditInfo(
                        insert = 0,
                        textFieldStatus = RemoteImeObject(start = 0, end = 7, value = "dijitsu 4k")
                    )
                )
            )
        )
        assertEquals(batchEdit, RemoteMessage.decode(batchEdit.encode()))

        val appLaunch = RemoteMessage(
            remoteAppLinkLaunchRequest = RemoteAppLinkLaunchRequest(
                appLink = "market://launch?id=com.trt.tabii.android"
            )
        )
        assertEquals(appLaunch, RemoteMessage.decode(appLaunch.encode()))
    }
}
