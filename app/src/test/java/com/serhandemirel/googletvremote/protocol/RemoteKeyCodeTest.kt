package com.serhandemirel.googletvremote.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteKeyCodeTest {

    @Test
    fun keyCodesMatchAndroidTvProtocolV2Spec() {
        assertEquals(0, RemoteKeyCode.KEYCODE_UNKNOWN.code)
        assertEquals(3, RemoteKeyCode.KEYCODE_HOME.code)
        assertEquals(4, RemoteKeyCode.KEYCODE_BACK.code)
        assertEquals(19, RemoteKeyCode.KEYCODE_DPAD_UP.code)
        assertEquals(20, RemoteKeyCode.KEYCODE_DPAD_DOWN.code)
        assertEquals(21, RemoteKeyCode.KEYCODE_DPAD_LEFT.code)
        assertEquals(22, RemoteKeyCode.KEYCODE_DPAD_RIGHT.code)
        assertEquals(23, RemoteKeyCode.KEYCODE_DPAD_CENTER.code)
        assertEquals(24, RemoteKeyCode.KEYCODE_VOLUME_UP.code)
        assertEquals(25, RemoteKeyCode.KEYCODE_VOLUME_DOWN.code)
        assertEquals(26, RemoteKeyCode.KEYCODE_POWER.code)
        assertEquals(66, RemoteKeyCode.KEYCODE_ENTER.code)
        assertEquals(67, RemoteKeyCode.KEYCODE_DEL.code)
        assertEquals(84, RemoteKeyCode.KEYCODE_SEARCH.code)
        assertEquals(85, RemoteKeyCode.KEYCODE_MEDIA_PLAY_PAUSE.code)
        assertEquals(164, RemoteKeyCode.KEYCODE_VOLUME_MUTE.code)
        assertEquals(166, RemoteKeyCode.KEYCODE_CHANNEL_UP.code)
        assertEquals(167, RemoteKeyCode.KEYCODE_CHANNEL_DOWN.code)
        assertEquals(172, RemoteKeyCode.KEYCODE_GUIDE.code)
        assertEquals(175, RemoteKeyCode.KEYCODE_CAPTIONS.code)
        assertEquals(176, RemoteKeyCode.KEYCODE_SETTINGS.code)
        assertEquals(178, RemoteKeyCode.KEYCODE_TV_INPUT.code)
        assertEquals(219, RemoteKeyCode.KEYCODE_ASSIST.code)
        assertEquals(220, RemoteKeyCode.KEYCODE_BRIGHTNESS_DOWN.code)
        assertEquals(221, RemoteKeyCode.KEYCODE_BRIGHTNESS_UP.code)
        assertEquals(255, RemoteKeyCode.KEYCODE_TV_ZOOM_MODE.code)
        assertEquals(257, RemoteKeyCode.KEYCODE_TV_MEDIA_CONTEXT_MENU.code)

        // Digits 0..9 map to 7..16
        assertEquals(7, RemoteKeyCode.KEYCODE_0.code)
        assertEquals(16, RemoteKeyCode.KEYCODE_9.code)

        // Color keys
        assertEquals(183, RemoteKeyCode.KEYCODE_PROG_RED.code)
        assertEquals(186, RemoteKeyCode.KEYCODE_PROG_BLUE.code)
    }

    @Test
    fun fromCodeAndDirection_roundTripAndUnknownFallback() {
        for (key in RemoteKeyCode.entries) {
            assertEquals(key, RemoteKeyCode.fromCode(key.code))
        }
        assertEquals(RemoteKeyCode.KEYCODE_UNKNOWN, RemoteKeyCode.fromCode(99999))

        for (dir in RemoteDirection.entries) {
            assertEquals(dir, RemoteDirection.fromValue(dir.value))
        }
        assertEquals(RemoteDirection.UNKNOWN_DIRECTION, RemoteDirection.fromValue(-1))
    }

    @Test
    fun remoteKeyInject_serializesShortAndLongPressDirections() {
        val cases = listOf(
            RemoteKeyInject(RemoteKeyCode.KEYCODE_DPAD_CENTER, RemoteDirection.SHORT),
            RemoteKeyInject(RemoteKeyCode.KEYCODE_VOLUME_UP, RemoteDirection.START_LONG),
            RemoteKeyInject(RemoteKeyCode.KEYCODE_VOLUME_UP, RemoteDirection.END_LONG),
            RemoteKeyInject(RemoteKeyCode.KEYCODE_POWER, RemoteDirection.SHORT)
        )
        for (inject in cases) {
            val wrapped = RemoteMessage(remoteKeyInject = inject)
            val decoded = RemoteMessage.decode(wrapped.encode())
            assertEquals(inject, decoded.remoteKeyInject)
        }
    }

    @Test
    fun irBlasterHelper_encodesStandard68EntryNecFrame() {
        val pattern = IrBlasterHelper.encodeNec(0x00BF, 0x0D)
        assertEquals(68, pattern.size)
        assertEquals(9000, pattern[0])
        assertEquals(4500, pattern[1])
        assertTrue(pattern.all { it > 0 })
    }
}
