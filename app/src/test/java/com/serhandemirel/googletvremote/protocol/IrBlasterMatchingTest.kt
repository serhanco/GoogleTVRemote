package com.serhandemirel.googletvremote.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IrBlasterMatchingTest {

    @Test
    fun vestelAndDijitsuFamilyTvsMatchPrimaryAndGenericPresets() {
        val names = listOf(
            "Dijitsu Google TV",
            "DIJITSU 55DS8800",
            "Vestel Android TV",
            "Regal 4K Smart",
            "Toshiba Living Room",
            "Telefunken TV",
            "Hi-Level 50UHL",
            "Sunny Google TV"
        )
        for (name in names) {
            assertTrue("Expected $name to be compatible", IrBlasterHelper.isCompatibleTv(name))
            assertEquals(
                listOf(IrTvPreset.VESTEL_DIJITSU, IrTvPreset.GENERIC_GOOGLE_TV),
                IrBlasterHelper.matchingPresetsForTv(name)
            )
            assertEquals(IrTvPreset.VESTEL_DIJITSU, IrBlasterHelper.defaultPresetForTv(name))
        }
    }

    @Test
    fun lgAndWebOsTvsMatchLgNecPreset() {
        val names = listOf("LG OLED C3", "lg tv", "Living Room webOS")
        for (name in names) {
            assertTrue(IrBlasterHelper.isCompatibleTv(name))
            assertEquals(listOf(IrTvPreset.LG_NEC), IrBlasterHelper.matchingPresetsForTv(name))
            assertEquals(IrTvPreset.LG_NEC, IrBlasterHelper.defaultPresetForTv(name))
        }
    }

    @Test
    fun tclHisenseThomsonTvsMatchTclHisensePreset() {
        val names = listOf("TCL Google TV", "Hisense U7K", "Thomson 43\"")
        for (name in names) {
            assertTrue(IrBlasterHelper.isCompatibleTv(name))
            assertEquals(listOf(IrTvPreset.TCL_HISENSE), IrBlasterHelper.matchingPresetsForTv(name))
            assertEquals(IrTvPreset.TCL_HISENSE, IrBlasterHelper.defaultPresetForTv(name))
        }
    }

    @Test
    fun unknownOrBlankTvNamesReturnEmptyAndFalse() {
        val unknown = listOf(null, "", "   ", "Sony Bravia", "Samsung QLED", "Xiaomi Mi Box", "Chromecast", "Bulgaria TV")
        for (name in unknown) {
            assertFalse("Expected $name to be incompatible", IrBlasterHelper.isCompatibleTv(name))
            assertTrue(IrBlasterHelper.matchingPresetsForTv(name).isEmpty())
            assertNull(IrBlasterHelper.defaultPresetForTv(name))
        }
    }

    @Test
    fun presetByNameResolvesKnownEnumsAndNullForInvalid() {
        assertEquals(IrTvPreset.VESTEL_DIJITSU, IrBlasterHelper.presetByName("VESTEL_DIJITSU"))
        assertEquals(IrTvPreset.LG_NEC, IrBlasterHelper.presetByName("LG_NEC"))
        assertNull(IrBlasterHelper.presetByName("UNKNOWN_BRAND"))
        assertNull(IrBlasterHelper.presetByName(null))
    }
}
