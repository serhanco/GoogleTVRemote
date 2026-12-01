package com.serhandemirel.googletvremote.protocol

import android.content.Context
import android.hardware.ConsumerIrManager
import java.util.Locale

/**
 * Common 38 kHz NEC TV power IR presets (useful on IR-equipped phones like Poco X6 Pro
 * to wake TVs from deep standby when Wi-Fi is asleep).
 */
enum class IrTvPreset(
    val displayName: String,
    val frequencyHz: Int,
    val necAddress: Int,
    val necCommand: Int
) {
    /** Common Vestel / Dijitsu / Turkish OEM Android TV NEC power code (address 0x04 / 0x00BF). */
    VESTEL_DIJITSU("Dijitsu / Vestel (NEC)", 38_000, 0x00BF, 0x0D),

    /** Generic Chinese / MStar / Realtek Google TV board NEC power code. */
    GENERIC_GOOGLE_TV("Generic Google TV (NEC)", 38_000, 0x00FF, 0x08),

    /** LG / standard NEC power toggle. */
    LG_NEC("LG / Standard (NEC)", 38_000, 0x04FB, 0x08),

    /** TCL / Hisense common NEC power toggle. */
    TCL_HISENSE("TCL / Hisense (NEC)", 38_000, 0x00BF, 0x00);

    fun toMicrosPattern(): IntArray = IrBlasterHelper.encodeNec(necAddress, necCommand)
}

/**
 * Optional hardware IR blaster helper backed by Android's [ConsumerIrManager].
 * Safely no-ops on devices without an IR emitter.
 */
class IrBlasterHelper(context: Context) {

    private val irManager: ConsumerIrManager? = try {
        context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
    } catch (_: Exception) {
        null
    }

    /** True if the device has a hardware IR emitter (e.g., Poco X6 Pro). */
    val hasIrEmitter: Boolean
        get() = try {
            irManager?.hasIrEmitter() == true
        } catch (_: Exception) {
            false
        }

    /**
     * Transmits the power IR code for [preset]. Returns `true` if transmitted, `false` if no IR
     * emitter is present or transmission failed.
     */
    fun transmitPower(preset: IrTvPreset = IrTvPreset.VESTEL_DIJITSU): Boolean {
        return transmitRaw(preset.frequencyHz, preset.toMicrosPattern())
    }

    /**
     * Transmits a raw IR pulse/space microsecond [patternMicros] at [frequencyHz].
     */
    fun transmitRaw(frequencyHz: Int, patternMicros: IntArray): Boolean {
        if (!hasIrEmitter || patternMicros.isEmpty() || frequencyHz <= 0) return false
        return try {
            irManager?.transmit(frequencyHz, patternMicros)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun matchingPresetsForTv(tvName: String?): List<IrTvPreset> =
        Companion.matchingPresetsForTv(tvName)

    fun isCompatibleTv(tvName: String?): Boolean =
        Companion.isCompatibleTv(tvName)

    fun defaultPresetForTv(tvName: String?): IrTvPreset? =
        Companion.defaultPresetForTv(tvName)

    companion object {
        private val VESTEL_DIJITSU_KEYWORDS = listOf(
            "dijitsu",
            "vestel",
            "regal",
            "toshiba",
            "telefunken",
            "hi-level",
            "sunny"
        )
        private val TCL_HISENSE_KEYWORDS = listOf(
            "tcl",
            "hisense",
            "thomson"
        )
        private val LG_WORD_REGEX = Regex("\\blg\\b")

        /**
         * Returns compatible [IrTvPreset] profiles for the given [tvName] (case-insensitive),
         * or an empty list if the TV brand is unknown / not matched.
         */
        fun matchingPresetsForTv(tvName: String?): List<IrTvPreset> {
            val normalized = tvName?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
                ?: return emptyList()

            if (VESTEL_DIJITSU_KEYWORDS.any { normalized.contains(it) }) {
                return listOf(IrTvPreset.VESTEL_DIJITSU, IrTvPreset.GENERIC_GOOGLE_TV)
            }
            if (normalized.contains("webos") || LG_WORD_REGEX.containsMatchIn(normalized)) {
                return listOf(IrTvPreset.LG_NEC)
            }
            if (TCL_HISENSE_KEYWORDS.any { normalized.contains(it) }) {
                return listOf(IrTvPreset.TCL_HISENSE)
            }
            return emptyList()
        }

        /**
         * Returns `true` if [tvName] matches a supported IR blaster brand profile.
         */
        fun isCompatibleTv(tvName: String?): Boolean = matchingPresetsForTv(tvName).isNotEmpty()

        /**
         * Returns the primary recommended [IrTvPreset] for [tvName], or `null` if incompatible.
         */
        fun defaultPresetForTv(tvName: String?): IrTvPreset? = matchingPresetsForTv(tvName).firstOrNull()

        /**
         * Resolves a persisted [IrTvPreset] enum name back to an [IrTvPreset], or `null`.
         */
        fun presetByName(name: String?): IrTvPreset? =
            name?.let { target -> IrTvPreset.entries.firstOrNull { it.name == target } }

        /**
         * Encodes a standard 32-bit NEC IR frame (address + command) into alternating
         * mark/space durations in microseconds.
         */
        fun encodeNec(address: Int, command: Int): IntArray {
            val addrLow = address and 0xFF
            val addrHigh = if (address > 0xFF) (address ushr 8) and 0xFF else addrLow.inv() and 0xFF
            val cmd = command and 0xFF
            val cmdInv = cmd.inv() and 0xFF

            val bits = IntArray(32)
            fun writeByteLsbFirst(byteVal: Int, offset: Int) {
                for (i in 0 until 8) {
                    bits[offset + i] = (byteVal ushr i) and 1
                }
            }
            writeByteLsbFirst(addrLow, 0)
            writeByteLsbFirst(addrHigh, 8)
            writeByteLsbFirst(cmd, 16)
            writeByteLsbFirst(cmdInv, 24)

            // Header (2) + 32 bits * 2 + stop mark (1) + trailing space (1) = 68 entries
            val pattern = IntArray(68)
            var idx = 0
            pattern[idx++] = 9000
            pattern[idx++] = 4500
            for (bit in bits) {
                pattern[idx++] = 560
                pattern[idx++] = if (bit == 1) 1690 else 560
            }
            pattern[idx++] = 560
            pattern[idx] = 40_000
            return pattern
        }
    }
}
