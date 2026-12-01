package com.serhandemirel.googletvremote.protocol

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

/**
 * Writes a varint length-prefixed Protobuf frame to [out] and flushes.
 */
fun writeVarintDelimited(out: OutputStream, payload: ByteArray) {
    var value = payload.size
    val header = ByteArrayOutputStream(5)
    while ((value and 0x7F.inv()) != 0) {
        header.write((value and 0x7F) or 0x80)
        value = value ushr 7
    }
    header.write(value and 0x7F)
    out.write(header.toByteArray())
    out.write(payload)
    out.flush()
}

/**
 * Reads a varint length-prefixed Protobuf frame from [input].
 */
fun readVarintDelimited(input: InputStream, maxSize: Int = 1_048_576): ByteArray {
    var length = 0
    var shift = 0
    while (true) {
        val b = input.read()
        if (b == -1) throw EOFException("Stream closed while reading varint length")
        length = length or ((b and 0x7F) shl shift)
        if ((b and 0x80) == 0) break
        shift += 7
        if (shift > 35) throw IOException("Malformed varint length")
    }
    if (length < 0 || length > maxSize) {
        throw IOException("Invalid frame length: $length")
    }
    val buffer = ByteArray(length)
    var offset = 0
    while (offset < length) {
        val read = input.read(buffer, offset, length - offset)
        if (read == -1) throw EOFException("Unexpected EOF reading frame payload ($offset/$length)")
        offset += read
    }
    return buffer
}

/**
 * Minimal zero-dependency Protobuf wire format encoder (proto3).
 */
class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun writeVarint(fieldNumber: Int, value: Int, writeDefault: Boolean = false) {
        if (!writeDefault && value == 0) return
        writeTag(fieldNumber, WIRE_VARINT)
        writeRawVarint64(value.toLong() and 0xFFFFFFFFL)
    }

    fun writeSignedInt32(fieldNumber: Int, value: Int, writeDefault: Boolean = false) {
        if (!writeDefault && value == 0) return
        writeTag(fieldNumber, WIRE_VARINT)
        // Proto3 int32 uses standard 2's complement varint (64-bit sign-extended for negative values)
        writeRawVarint64(value.toLong())
    }

    fun writeVarintLong(fieldNumber: Int, value: Long, writeDefault: Boolean = false) {
        if (!writeDefault && value == 0L) return
        writeTag(fieldNumber, WIRE_VARINT)
        writeRawVarint64(value)
    }

    fun writeBool(fieldNumber: Int, value: Boolean, writeDefault: Boolean = false) {
        if (!writeDefault && !value) return
        writeTag(fieldNumber, WIRE_VARINT)
        out.write(if (value) 1 else 0)
    }

    fun writeString(fieldNumber: Int, value: String, writeDefault: Boolean = false) {
        if (!writeDefault && value.isEmpty()) return
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        writeTag(fieldNumber, WIRE_LENGTH_DELIMITED)
        writeRawVarint64(bytes.size.toLong())
        out.write(bytes)
    }

    fun writeBytes(fieldNumber: Int, value: ByteArray, writeDefault: Boolean = false) {
        if (!writeDefault && value.isEmpty()) return
        writeTag(fieldNumber, WIRE_LENGTH_DELIMITED)
        writeRawVarint64(value.size.toLong())
        out.write(value)
    }

    /**
     * Writes an embedded message field. Always writes the tag and length even when [encoded] is empty,
     * preserving submessage presence in proto3 (e.g. PairingConfigurationAck, RemoteStart(false)).
     */
    fun writeMessage(fieldNumber: Int, encoded: ByteArray) {
        writeTag(fieldNumber, WIRE_LENGTH_DELIMITED)
        writeRawVarint64(encoded.size.toLong())
        out.write(encoded)
    }

    fun toByteArray(): ByteArray = out.toByteArray()

    private fun writeTag(fieldNumber: Int, wireType: Int) {
        writeRawVarint64(((fieldNumber shl 3) or wireType).toLong())
    }

    private fun writeRawVarint64(initial: Long) {
        var value = initial
        while ((value and 0x7FL.inv()) != 0L) {
            out.write(((value.toInt() and 0x7F) or 0x80))
            value = value ushr 7
        }
        out.write(value.toInt() and 0x7F)
    }

    companion object {
        const val WIRE_VARINT = 0
        const val WIRE_FIXED64 = 1
        const val WIRE_LENGTH_DELIMITED = 2
        const val WIRE_FIXED32 = 5
    }
}

/**
 * Minimal zero-dependency Protobuf wire format decoder (proto3).
 */
class ProtoReader(
    private val data: ByteArray,
    offset: Int = 0,
    length: Int = data.size
) {
    private var pos = offset
    private val end = offset + length

    fun hasRemaining(): Boolean = pos < end

    /**
     * Reads the next field tag, or returns 0 if at end of buffer.
     */
    fun readTag(): Int {
        if (!hasRemaining()) return 0
        val tag = readVarint().toInt()
        if (tag == 0) throw IOException("Invalid protobuf tag 0")
        return tag
    }

    fun readVarint(): Long {
        var result = 0L
        var shift = 0
        while (shift < 64) {
            if (pos >= end) throw EOFException("Truncated varint in protobuf payload")
            val b = data[pos++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) return result
            shift += 7
        }
        throw IOException("Malformed varint (exceeds 64 bits)")
    }

    fun readInt(): Int = readVarint().toInt()

    fun readBool(): Boolean = readVarint() != 0L

    fun readBytes(): ByteArray {
        val len = readVarint().toInt()
        if (len < 0 || pos + len > end) {
            throw IOException("Invalid length-delimited field length: $len")
        }
        val slice = data.copyOfRange(pos, pos + len)
        pos += len
        return slice
    }

    fun readString(): String = String(readBytes(), StandardCharsets.UTF_8)

    fun skipField(wireType: Int) {
        when (wireType) {
            ProtoWriter.WIRE_VARINT -> readVarint()
            ProtoWriter.WIRE_FIXED64 -> skipBytes(8)
            ProtoWriter.WIRE_LENGTH_DELIMITED -> {
                val len = readVarint().toInt()
                if (len < 0) throw IOException("Negative length while skipping field")
                skipBytes(len)
            }
            ProtoWriter.WIRE_FIXED32 -> skipBytes(4)
            else -> throw IOException("Unsupported protobuf wire type: $wireType")
        }
    }

    private fun skipBytes(count: Int) {
        if (count < 0 || pos + count > end) {
            throw EOFException("Unexpected EOF skipping $count bytes")
        }
        pos += count
    }

    companion object {
        fun fieldNumber(tag: Int): Int = tag ushr 3
        fun wireType(tag: Int): Int = tag and 0x07
    }
}

// ============================================================================
// Pairing Protocol Messages (pairingmessage.proto)
// ============================================================================

enum class PairingEncodingType(val value: Int) {
    ENCODING_TYPE_UNKNOWN(0),
    ENCODING_TYPE_ALPHANUMERIC(1),
    ENCODING_TYPE_NUMERIC(2),
    ENCODING_TYPE_HEXADECIMAL(3),
    ENCODING_TYPE_QRCODE(4);

    companion object {
        fun fromValue(value: Int): PairingEncodingType =
            entries.firstOrNull { it.value == value } ?: ENCODING_TYPE_UNKNOWN
    }
}

enum class PairingRoleType(val value: Int) {
    ROLE_TYPE_UNKNOWN(0),
    ROLE_TYPE_INPUT(1),
    ROLE_TYPE_OUTPUT(2);

    companion object {
        fun fromValue(value: Int): PairingRoleType =
            entries.firstOrNull { it.value == value } ?: ROLE_TYPE_UNKNOWN
    }
}

enum class PairingStatus(val value: Int) {
    UNKNOWN(0),
    STATUS_OK(200),
    STATUS_ERROR(400),
    STATUS_BAD_CONFIGURATION(401),
    STATUS_BAD_SECRET(402);

    companion object {
        fun fromValue(value: Int): PairingStatus =
            entries.firstOrNull { it.value == value } ?: UNKNOWN
    }
}

data class PairingRequest(
    val serviceName: String = "",
    val clientName: String = ""
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeString(1, serviceName)
        writeString(2, clientName)
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): PairingRequest {
            var serviceName = ""
            var clientName = ""
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> serviceName = reader.readString()
                    2 -> clientName = reader.readString()
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return PairingRequest(serviceName, clientName)
        }
    }
}

data class PairingRequestAck(
    val serverName: String = ""
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeString(1, serverName)
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): PairingRequestAck {
            var serverName = ""
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> serverName = reader.readString()
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return PairingRequestAck(serverName)
        }
    }
}

data class PairingEncoding(
    val type: PairingEncodingType = PairingEncodingType.ENCODING_TYPE_UNKNOWN,
    val symbolLength: Int = 0
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeVarint(1, type.value)
        writeVarint(2, symbolLength)
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): PairingEncoding {
            var type = PairingEncodingType.ENCODING_TYPE_UNKNOWN
            var symbolLength = 0
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> type = PairingEncodingType.fromValue(reader.readInt())
                    2 -> symbolLength = reader.readInt()
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return PairingEncoding(type, symbolLength)
        }
    }
}

data class PairingOption(
    val inputEncodings: List<PairingEncoding> = emptyList(),
    val outputEncodings: List<PairingEncoding> = emptyList(),
    val preferredRole: PairingRoleType = PairingRoleType.ROLE_TYPE_UNKNOWN
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        inputEncodings.forEach { writeMessage(1, it.encode()) }
        outputEncodings.forEach { writeMessage(2, it.encode()) }
        writeVarint(3, preferredRole.value)
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): PairingOption {
            val inputEncodings = mutableListOf<PairingEncoding>()
            val outputEncodings = mutableListOf<PairingEncoding>()
            var preferredRole = PairingRoleType.ROLE_TYPE_UNKNOWN
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> inputEncodings += PairingEncoding.decode(reader.readBytes())
                    2 -> outputEncodings += PairingEncoding.decode(reader.readBytes())
                    3 -> preferredRole = PairingRoleType.fromValue(reader.readInt())
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return PairingOption(inputEncodings, outputEncodings, preferredRole)
        }
    }
}

data class PairingConfiguration(
    val encoding: PairingEncoding? = null,
    val clientRole: PairingRoleType = PairingRoleType.ROLE_TYPE_UNKNOWN
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        encoding?.let { writeMessage(1, it.encode()) }
        writeVarint(2, clientRole.value)
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): PairingConfiguration {
            var encoding: PairingEncoding? = null
            var clientRole = PairingRoleType.ROLE_TYPE_UNKNOWN
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> encoding = PairingEncoding.decode(reader.readBytes())
                    2 -> clientRole = PairingRoleType.fromValue(reader.readInt())
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return PairingConfiguration(encoding, clientRole)
        }
    }
}

data object PairingConfigurationAck {
    fun encode(): ByteArray = ByteArray(0)
    fun decode(bytes: ByteArray): PairingConfigurationAck = this
}

data class PairingSecretMessage(
    val secret: ByteArray = ByteArray(0)
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeBytes(1, secret)
    }.toByteArray()

    override fun equals(other: Any?): Boolean =
        this === other || (other is PairingSecretMessage && secret.contentEquals(other.secret))

    override fun hashCode(): Int = secret.contentHashCode()

    companion object {
        fun decode(bytes: ByteArray): PairingSecretMessage {
            var secret = ByteArray(0)
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> secret = reader.readBytes()
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return PairingSecretMessage(secret)
        }
    }
}

data class PairingSecretAck(
    val secret: ByteArray = ByteArray(0)
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeBytes(1, secret)
    }.toByteArray()

    override fun equals(other: Any?): Boolean =
        this === other || (other is PairingSecretAck && secret.contentEquals(other.secret))

    override fun hashCode(): Int = secret.contentHashCode()

    companion object {
        fun decode(bytes: ByteArray): PairingSecretAck {
            var secret = ByteArray(0)
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> secret = reader.readBytes()
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return PairingSecretAck(secret)
        }
    }
}

data class PairingMessage(
    val protocolVersion: Int = 2,
    val status: PairingStatus = PairingStatus.STATUS_OK,
    val requestCase: Int = 0,
    val pairingRequest: PairingRequest? = null,
    val pairingRequestAck: PairingRequestAck? = null,
    val pairingOption: PairingOption? = null,
    val pairingConfiguration: PairingConfiguration? = null,
    val pairingConfigurationAck: PairingConfigurationAck? = null,
    val pairingSecret: PairingSecretMessage? = null,
    val pairingSecretAck: PairingSecretAck? = null
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeSignedInt32(1, protocolVersion)
        writeVarint(2, status.value)
        writeSignedInt32(3, requestCase)
        pairingRequest?.let { writeMessage(10, it.encode()) }
        pairingRequestAck?.let { writeMessage(11, it.encode()) }
        pairingOption?.let { writeMessage(20, it.encode()) }
        pairingConfiguration?.let { writeMessage(30, it.encode()) }
        pairingConfigurationAck?.let { writeMessage(31, it.encode()) }
        pairingSecret?.let { writeMessage(40, it.encode()) }
        pairingSecretAck?.let { writeMessage(41, it.encode()) }
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): PairingMessage {
            var protocolVersion = 0
            var status = PairingStatus.UNKNOWN
            var requestCase = 0
            var pairingRequest: PairingRequest? = null
            var pairingRequestAck: PairingRequestAck? = null
            var pairingOption: PairingOption? = null
            var pairingConfiguration: PairingConfiguration? = null
            var pairingConfigurationAck: PairingConfigurationAck? = null
            var pairingSecret: PairingSecretMessage? = null
            var pairingSecretAck: PairingSecretAck? = null

            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> protocolVersion = reader.readInt()
                    2 -> status = PairingStatus.fromValue(reader.readInt())
                    3 -> requestCase = reader.readInt()
                    10 -> pairingRequest = PairingRequest.decode(reader.readBytes())
                    11 -> pairingRequestAck = PairingRequestAck.decode(reader.readBytes())
                    20 -> pairingOption = PairingOption.decode(reader.readBytes())
                    30 -> pairingConfiguration = PairingConfiguration.decode(reader.readBytes())
                    31 -> pairingConfigurationAck = PairingConfigurationAck.decode(reader.readBytes())
                    40 -> pairingSecret = PairingSecretMessage.decode(reader.readBytes())
                    41 -> pairingSecretAck = PairingSecretAck.decode(reader.readBytes())
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return PairingMessage(
                protocolVersion = protocolVersion,
                status = status,
                requestCase = requestCase,
                pairingRequest = pairingRequest,
                pairingRequestAck = pairingRequestAck,
                pairingOption = pairingOption,
                pairingConfiguration = pairingConfiguration,
                pairingConfigurationAck = pairingConfigurationAck,
                pairingSecret = pairingSecret,
                pairingSecretAck = pairingSecretAck
            )
        }
    }
}

// ============================================================================
// Remote Control Protocol Messages (remotemessage.proto)
// ============================================================================

data class RemoteAppLinkLaunchRequest(val appLink: String = "") {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeString(1, appLink)
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemoteAppLinkLaunchRequest {
            var appLink = ""
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> appLink = reader.readString()
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteAppLinkLaunchRequest(appLink)
        }
    }
}

data object RemoteResetPreferredAudioDevice {
    fun encode(): ByteArray = ByteArray(0)
    fun decode(bytes: ByteArray): RemoteResetPreferredAudioDevice = this
}

data object RemoteSetPreferredAudioDevice {
    fun encode(): ByteArray = ByteArray(0)
    fun decode(bytes: ByteArray): RemoteSetPreferredAudioDevice = this
}

data object RemoteAdjustVolumeLevel {
    fun encode(): ByteArray = ByteArray(0)
    fun decode(bytes: ByteArray): RemoteAdjustVolumeLevel = this
}

data class RemoteSetVolumeLevel(
    val unknown1: Int = 0,
    val unknown2: Int = 0,
    val playerModel: String = "",
    val unknown4: Int = 0,
    val unknown5: Int = 0,
    val volumeMax: Int = 0,
    val volumeLevel: Int = 0,
    val volumeMuted: Boolean = false
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeVarint(1, unknown1)
        writeVarint(2, unknown2)
        writeString(3, playerModel)
        writeVarint(4, unknown4)
        writeVarint(5, unknown5)
        writeVarint(6, volumeMax)
        writeVarint(7, volumeLevel)
        writeBool(8, volumeMuted)
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemoteSetVolumeLevel {
            var u1 = 0
            var u2 = 0
            var playerModel = ""
            var u4 = 0
            var u5 = 0
            var volumeMax = 0
            var volumeLevel = 0
            var volumeMuted = false
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> u1 = reader.readInt()
                    2 -> u2 = reader.readInt()
                    3 -> playerModel = reader.readString()
                    4 -> u4 = reader.readInt()
                    5 -> u5 = reader.readInt()
                    6 -> volumeMax = reader.readInt()
                    7 -> volumeLevel = reader.readInt()
                    8 -> volumeMuted = reader.readBool()
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteSetVolumeLevel(u1, u2, playerModel, u4, u5, volumeMax, volumeLevel, volumeMuted)
        }
    }
}

data class RemoteStart(val started: Boolean = false) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeBool(1, started)
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemoteStart {
            var started = false
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> started = reader.readBool()
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteStart(started)
        }
    }
}

data class RemoteVoiceBegin(
    val sessionId: Int = 0,
    val packageName: String = ""
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeSignedInt32(1, sessionId)
        writeString(2, packageName)
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemoteVoiceBegin {
            var sessionId = 0
            var packageName = ""
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> sessionId = reader.readInt()
                    2 -> packageName = reader.readString()
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteVoiceBegin(sessionId, packageName)
        }
    }
}

data class RemoteVoicePayload(
    val sessionId: Int = 0,
    val samples: ByteArray = ByteArray(0)
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeSignedInt32(1, sessionId)
        writeBytes(2, samples)
    }.toByteArray()

    override fun equals(other: Any?): Boolean =
        this === other || (other is RemoteVoicePayload && sessionId == other.sessionId && samples.contentEquals(other.samples))

    override fun hashCode(): Int = 31 * sessionId + samples.contentHashCode()

    companion object {
        fun decode(bytes: ByteArray): RemoteVoicePayload {
            var sessionId = 0
            var samples = ByteArray(0)
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> sessionId = reader.readInt()
                    2 -> samples = reader.readBytes()
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteVoicePayload(sessionId, samples)
        }
    }
}

data class RemoteVoiceEnd(val sessionId: Int = 0) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeSignedInt32(1, sessionId)
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemoteVoiceEnd {
            var sessionId = 0
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> sessionId = reader.readInt()
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteVoiceEnd(sessionId)
        }
    }
}

data class RemoteTextFieldStatus(
    val counterField: Int = 0,
    val value: String = "",
    val start: Int = 0,
    val end: Int = 0,
    val int5: Int = 0,
    val label: String = ""
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeSignedInt32(1, counterField)
        writeString(2, value)
        writeSignedInt32(3, start)
        writeSignedInt32(4, end)
        writeSignedInt32(5, int5)
        writeString(6, label)
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemoteTextFieldStatus {
            var counterField = 0
            var value = ""
            var start = 0
            var end = 0
            var int5 = 0
            var label = ""
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> counterField = reader.readInt()
                    2 -> value = reader.readString()
                    3 -> start = reader.readInt()
                    4 -> end = reader.readInt()
                    5 -> int5 = reader.readInt()
                    6 -> label = reader.readString()
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteTextFieldStatus(counterField, value, start, end, int5, label)
        }
    }
}

data class RemoteImeShowRequest(
    val remoteTextFieldStatus: RemoteTextFieldStatus? = null
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        remoteTextFieldStatus?.let { writeMessage(2, it.encode()) }
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemoteImeShowRequest {
            var status: RemoteTextFieldStatus? = null
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    2 -> status = RemoteTextFieldStatus.decode(reader.readBytes())
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteImeShowRequest(status)
        }
    }
}

data class RemoteImeObject(
    val start: Int = 0,
    val end: Int = 0,
    val value: String = ""
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeSignedInt32(1, start)
        writeSignedInt32(2, end)
        writeString(3, value)
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemoteImeObject {
            var start = 0
            var end = 0
            var value = ""
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> start = reader.readInt()
                    2 -> end = reader.readInt()
                    3 -> value = reader.readString()
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteImeObject(start, end, value)
        }
    }
}

data class RemoteEditInfo(
    val insert: Int = 0,
    val textFieldStatus: RemoteImeObject? = null
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeSignedInt32(1, insert)
        textFieldStatus?.let { writeMessage(2, it.encode()) }
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemoteEditInfo {
            var insert = 0
            var textFieldStatus: RemoteImeObject? = null
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> insert = reader.readInt()
                    2 -> textFieldStatus = RemoteImeObject.decode(reader.readBytes())
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteEditInfo(insert, textFieldStatus)
        }
    }
}

data class RemoteImeBatchEdit(
    val imeCounter: Int = 0,
    val fieldCounter: Int = 0,
    val editInfo: List<RemoteEditInfo> = emptyList()
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeSignedInt32(1, imeCounter)
        writeSignedInt32(2, fieldCounter)
        editInfo.forEach { writeMessage(3, it.encode()) }
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemoteImeBatchEdit {
            var imeCounter = 0
            var fieldCounter = 0
            val editInfo = mutableListOf<RemoteEditInfo>()
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> imeCounter = reader.readInt()
                    2 -> fieldCounter = reader.readInt()
                    3 -> editInfo += RemoteEditInfo.decode(reader.readBytes())
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteImeBatchEdit(imeCounter, fieldCounter, editInfo)
        }
    }
}

data class RemoteAppInfo(
    val counter: Int = 0,
    val int2: Int = 0,
    val int3: Int = 0,
    val int4: String = "",
    val int7: Int = 0,
    val int8: Int = 0,
    val label: String = "",
    val appPackage: String = "",
    val int13: Int = 0
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeSignedInt32(1, counter)
        writeSignedInt32(2, int2)
        writeSignedInt32(3, int3)
        writeString(4, int4)
        writeSignedInt32(7, int7)
        writeSignedInt32(8, int8)
        writeString(10, label)
        writeString(12, appPackage)
        writeSignedInt32(13, int13)
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemoteAppInfo {
            var counter = 0
            var int2 = 0
            var int3 = 0
            var int4 = ""
            var int7 = 0
            var int8 = 0
            var label = ""
            var appPackage = ""
            var int13 = 0
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> counter = reader.readInt()
                    2 -> int2 = reader.readInt()
                    3 -> int3 = reader.readInt()
                    4 -> int4 = reader.readString()
                    7 -> int7 = reader.readInt()
                    8 -> int8 = reader.readInt()
                    10 -> label = reader.readString()
                    12 -> appPackage = reader.readString()
                    13 -> int13 = reader.readInt()
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteAppInfo(counter, int2, int3, int4, int7, int8, label, appPackage, int13)
        }
    }
}

data class RemoteImeKeyInject(
    val appInfo: RemoteAppInfo? = null,
    val textFieldStatus: RemoteTextFieldStatus? = null
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        appInfo?.let { writeMessage(1, it.encode()) }
        textFieldStatus?.let { writeMessage(2, it.encode()) }
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemoteImeKeyInject {
            var appInfo: RemoteAppInfo? = null
            var textFieldStatus: RemoteTextFieldStatus? = null
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> appInfo = RemoteAppInfo.decode(reader.readBytes())
                    2 -> textFieldStatus = RemoteTextFieldStatus.decode(reader.readBytes())
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteImeKeyInject(appInfo, textFieldStatus)
        }
    }
}

data class RemoteKeyInject(
    val keyCode: RemoteKeyCode = RemoteKeyCode.KEYCODE_UNKNOWN,
    val direction: RemoteDirection = RemoteDirection.UNKNOWN_DIRECTION
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeVarint(1, keyCode.code)
        writeVarint(2, direction.value)
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemoteKeyInject {
            var keyCode = RemoteKeyCode.KEYCODE_UNKNOWN
            var direction = RemoteDirection.UNKNOWN_DIRECTION
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> keyCode = RemoteKeyCode.fromCode(reader.readInt())
                    2 -> direction = RemoteDirection.fromValue(reader.readInt())
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteKeyInject(keyCode, direction)
        }
    }
}

data class RemotePingResponse(val val1: Int = 0) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeSignedInt32(1, val1)
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemotePingResponse {
            var val1 = 0
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> val1 = reader.readInt()
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemotePingResponse(val1)
        }
    }
}

data class RemotePingRequest(
    val val1: Int = 0,
    val val2: Int = 0
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeSignedInt32(1, val1)
        writeSignedInt32(2, val2)
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemotePingRequest {
            var val1 = 0
            var val2 = 0
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> val1 = reader.readInt()
                    2 -> val2 = reader.readInt()
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemotePingRequest(val1, val2)
        }
    }
}

data class RemoteSetActive(val active: Int = 0) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeSignedInt32(1, active)
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemoteSetActive {
            var active = 0
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> active = reader.readInt()
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteSetActive(active)
        }
    }
}

data class RemoteDeviceInfo(
    val model: String = "",
    val vendor: String = "",
    val unknown1: Int = 1,
    val unknown2: String = "1",
    val packageName: String = "",
    val appVersion: String = ""
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeString(1, model)
        writeString(2, vendor)
        writeSignedInt32(3, unknown1)
        writeString(4, unknown2)
        writeString(5, packageName)
        writeString(6, appVersion)
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemoteDeviceInfo {
            var model = ""
            var vendor = ""
            var unknown1 = 0
            var unknown2 = ""
            var packageName = ""
            var appVersion = ""
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> model = reader.readString()
                    2 -> vendor = reader.readString()
                    3 -> unknown1 = reader.readInt()
                    4 -> unknown2 = reader.readString()
                    5 -> packageName = reader.readString()
                    6 -> appVersion = reader.readString()
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteDeviceInfo(model, vendor, unknown1, unknown2, packageName, appVersion)
        }
    }
}

data class RemoteConfigure(
    val code1: Int = 0,
    val deviceInfo: RemoteDeviceInfo? = null
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeSignedInt32(1, code1)
        deviceInfo?.let { writeMessage(2, it.encode()) }
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemoteConfigure {
            var code1 = 0
            var deviceInfo: RemoteDeviceInfo? = null
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> code1 = reader.readInt()
                    2 -> deviceInfo = RemoteDeviceInfo.decode(reader.readBytes())
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteConfigure(code1, deviceInfo)
        }
    }
}

data class RemoteError(
    val value: Boolean = false,
    val message: RemoteMessage? = null
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        writeBool(1, value)
        message?.let { writeMessage(2, it.encode()) }
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemoteError {
            var value = false
            var message: RemoteMessage? = null
            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> value = reader.readBool()
                    2 -> message = RemoteMessage.decode(reader.readBytes())
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteError(value, message)
        }
    }
}

data class RemoteMessage(
    val remoteConfigure: RemoteConfigure? = null,
    val remoteSetActive: RemoteSetActive? = null,
    val remoteError: RemoteError? = null,
    val remotePingRequest: RemotePingRequest? = null,
    val remotePingResponse: RemotePingResponse? = null,
    val remoteKeyInject: RemoteKeyInject? = null,
    val remoteImeKeyInject: RemoteImeKeyInject? = null,
    val remoteImeBatchEdit: RemoteImeBatchEdit? = null,
    val remoteImeShowRequest: RemoteImeShowRequest? = null,
    val remoteVoiceBegin: RemoteVoiceBegin? = null,
    val remoteVoicePayload: RemoteVoicePayload? = null,
    val remoteVoiceEnd: RemoteVoiceEnd? = null,
    val remoteStart: RemoteStart? = null,
    val remoteSetVolumeLevel: RemoteSetVolumeLevel? = null,
    val remoteAdjustVolumeLevel: RemoteAdjustVolumeLevel? = null,
    val remoteSetPreferredAudioDevice: RemoteSetPreferredAudioDevice? = null,
    val remoteResetPreferredAudioDevice: RemoteResetPreferredAudioDevice? = null,
    val remoteAppLinkLaunchRequest: RemoteAppLinkLaunchRequest? = null
) {
    fun encode(): ByteArray = ProtoWriter().apply {
        remoteConfigure?.let { writeMessage(1, it.encode()) }
        remoteSetActive?.let { writeMessage(2, it.encode()) }
        remoteError?.let { writeMessage(3, it.encode()) }
        remotePingRequest?.let { writeMessage(8, it.encode()) }
        remotePingResponse?.let { writeMessage(9, it.encode()) }
        remoteKeyInject?.let { writeMessage(10, it.encode()) }
        remoteImeKeyInject?.let { writeMessage(20, it.encode()) }
        remoteImeBatchEdit?.let { writeMessage(21, it.encode()) }
        remoteImeShowRequest?.let { writeMessage(22, it.encode()) }
        remoteVoiceBegin?.let { writeMessage(30, it.encode()) }
        remoteVoicePayload?.let { writeMessage(31, it.encode()) }
        remoteVoiceEnd?.let { writeMessage(32, it.encode()) }
        remoteStart?.let { writeMessage(40, it.encode()) }
        remoteSetVolumeLevel?.let { writeMessage(50, it.encode()) }
        remoteAdjustVolumeLevel?.let { writeMessage(51, it.encode()) }
        remoteSetPreferredAudioDevice?.let { writeMessage(60, it.encode()) }
        remoteResetPreferredAudioDevice?.let { writeMessage(61, it.encode()) }
        remoteAppLinkLaunchRequest?.let { writeMessage(90, it.encode()) }
    }.toByteArray()

    companion object {
        fun decode(bytes: ByteArray): RemoteMessage {
            var remoteConfigure: RemoteConfigure? = null
            var remoteSetActive: RemoteSetActive? = null
            var remoteError: RemoteError? = null
            var remotePingRequest: RemotePingRequest? = null
            var remotePingResponse: RemotePingResponse? = null
            var remoteKeyInject: RemoteKeyInject? = null
            var remoteImeKeyInject: RemoteImeKeyInject? = null
            var remoteImeBatchEdit: RemoteImeBatchEdit? = null
            var remoteImeShowRequest: RemoteImeShowRequest? = null
            var remoteVoiceBegin: RemoteVoiceBegin? = null
            var remoteVoicePayload: RemoteVoicePayload? = null
            var remoteVoiceEnd: RemoteVoiceEnd? = null
            var remoteStart: RemoteStart? = null
            var remoteSetVolumeLevel: RemoteSetVolumeLevel? = null
            var remoteAdjustVolumeLevel: RemoteAdjustVolumeLevel? = null
            var remoteSetPreferredAudioDevice: RemoteSetPreferredAudioDevice? = null
            var remoteResetPreferredAudioDevice: RemoteResetPreferredAudioDevice? = null
            var remoteAppLinkLaunchRequest: RemoteAppLinkLaunchRequest? = null

            val reader = ProtoReader(bytes)
            while (reader.hasRemaining()) {
                val tag = reader.readTag()
                when (ProtoReader.fieldNumber(tag)) {
                    1 -> remoteConfigure = RemoteConfigure.decode(reader.readBytes())
                    2 -> remoteSetActive = RemoteSetActive.decode(reader.readBytes())
                    3 -> remoteError = RemoteError.decode(reader.readBytes())
                    8 -> remotePingRequest = RemotePingRequest.decode(reader.readBytes())
                    9 -> remotePingResponse = RemotePingResponse.decode(reader.readBytes())
                    10 -> remoteKeyInject = RemoteKeyInject.decode(reader.readBytes())
                    20 -> remoteImeKeyInject = RemoteImeKeyInject.decode(reader.readBytes())
                    21 -> remoteImeBatchEdit = RemoteImeBatchEdit.decode(reader.readBytes())
                    22 -> remoteImeShowRequest = RemoteImeShowRequest.decode(reader.readBytes())
                    30 -> remoteVoiceBegin = RemoteVoiceBegin.decode(reader.readBytes())
                    31 -> remoteVoicePayload = RemoteVoicePayload.decode(reader.readBytes())
                    32 -> remoteVoiceEnd = RemoteVoiceEnd.decode(reader.readBytes())
                    40 -> remoteStart = RemoteStart.decode(reader.readBytes())
                    50 -> remoteSetVolumeLevel = RemoteSetVolumeLevel.decode(reader.readBytes())
                    51 -> remoteAdjustVolumeLevel = RemoteAdjustVolumeLevel.decode(reader.readBytes())
                    60 -> remoteSetPreferredAudioDevice = RemoteSetPreferredAudioDevice.decode(reader.readBytes())
                    61 -> remoteResetPreferredAudioDevice = RemoteResetPreferredAudioDevice.decode(reader.readBytes())
                    90 -> remoteAppLinkLaunchRequest = RemoteAppLinkLaunchRequest.decode(reader.readBytes())
                    else -> reader.skipField(ProtoReader.wireType(tag))
                }
            }
            return RemoteMessage(
                remoteConfigure = remoteConfigure,
                remoteSetActive = remoteSetActive,
                remoteError = remoteError,
                remotePingRequest = remotePingRequest,
                remotePingResponse = remotePingResponse,
                remoteKeyInject = remoteKeyInject,
                remoteImeKeyInject = remoteImeKeyInject,
                remoteImeBatchEdit = remoteImeBatchEdit,
                remoteImeShowRequest = remoteImeShowRequest,
                remoteVoiceBegin = remoteVoiceBegin,
                remoteVoicePayload = remoteVoicePayload,
                remoteVoiceEnd = remoteVoiceEnd,
                remoteStart = remoteStart,
                remoteSetVolumeLevel = remoteSetVolumeLevel,
                remoteAdjustVolumeLevel = remoteAdjustVolumeLevel,
                remoteSetPreferredAudioDevice = remoteSetPreferredAudioDevice,
                remoteResetPreferredAudioDevice = remoteResetPreferredAudioDevice,
                remoteAppLinkLaunchRequest = remoteAppLinkLaunchRequest
            )
        }
    }
}
