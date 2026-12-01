package com.serhandemirel.googletvremote.protocol

/**
 * Direction of a remote key event in Android TV Remote Protocol v2.
 */
enum class RemoteDirection(val value: Int) {
    UNKNOWN_DIRECTION(0),
    START_LONG(1),
    END_LONG(2),
    SHORT(3);

    companion object {
        fun fromValue(value: Int): RemoteDirection =
            entries.firstOrNull { it.value == value } ?: UNKNOWN_DIRECTION
    }
}

/**
 * Android TV Remote Protocol v2 key codes (mirrors Android KeyEvent.KEYCODE_* values).
 */
enum class RemoteKeyCode(val code: Int) {
    KEYCODE_UNKNOWN(0),

    // Navigation
    KEYCODE_HOME(3),
    KEYCODE_BACK(4),
    KEYCODE_DPAD_UP(19),
    KEYCODE_DPAD_DOWN(20),
    KEYCODE_DPAD_LEFT(21),
    KEYCODE_DPAD_RIGHT(22),
    KEYCODE_DPAD_CENTER(23),
    KEYCODE_MENU(82),

    // Numbers 0-9
    KEYCODE_0(7),
    KEYCODE_1(8),
    KEYCODE_2(9),
    KEYCODE_3(10),
    KEYCODE_4(11),
    KEYCODE_5(12),
    KEYCODE_6(13),
    KEYCODE_7(14),
    KEYCODE_8(15),
    KEYCODE_9(16),

    // Volume & Power
    KEYCODE_VOLUME_UP(24),
    KEYCODE_VOLUME_DOWN(25),
    KEYCODE_POWER(26),
    KEYCODE_MUTE(91),
    KEYCODE_VOLUME_MUTE(164),
    KEYCODE_SLEEP(223),
    KEYCODE_WAKEUP(224),

    // Text / Editing
    KEYCODE_SPACE(62),
    KEYCODE_ENTER(66),
    KEYCODE_DEL(67),

    // Search & Assistant
    KEYCODE_SEARCH(84),
    KEYCODE_ASSIST(219),

    // Media Playback
    KEYCODE_MEDIA_PLAY_PAUSE(85),
    KEYCODE_MEDIA_STOP(86),
    KEYCODE_MEDIA_NEXT(87),
    KEYCODE_MEDIA_PREVIOUS(88),
    KEYCODE_MEDIA_REWIND(89),
    KEYCODE_MEDIA_FAST_FORWARD(90),
    KEYCODE_MEDIA_PLAY(126),
    KEYCODE_MEDIA_PAUSE(127),

    // TV / Channels / System
    KEYCODE_INFO(165),
    KEYCODE_CHANNEL_UP(166),
    KEYCODE_CHANNEL_DOWN(167),
    KEYCODE_GUIDE(172),
    KEYCODE_CAPTIONS(175),
    KEYCODE_SETTINGS(176),
    KEYCODE_TV_INPUT(178),
    KEYCODE_BRIGHTNESS_DOWN(220),
    KEYCODE_BRIGHTNESS_UP(221),
    KEYCODE_TV_ZOOM_MODE(255),
    KEYCODE_TV_MEDIA_CONTEXT_MENU(257),

    // Color Keys
    KEYCODE_PROG_RED(183),
    KEYCODE_PROG_GREEN(184),
    KEYCODE_PROG_YELLOW(185),
    KEYCODE_PROG_BLUE(186);

    companion object {
        private val byCode: Map<Int, RemoteKeyCode> = entries.associateBy { it.code }

        fun fromCode(code: Int): RemoteKeyCode = byCode[code] ?: KEYCODE_UNKNOWN
    }
}
