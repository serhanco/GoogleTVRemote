package com.serhandemirel.googletvremote.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView

class RemoteHaptics(
    private val enabled: Boolean,
    private val view: View,
    private val composeHaptic: HapticFeedback
) {
    fun tap() {
        if (!enabled) return
        val performed = view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (!performed) {
            composeHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    fun tick() {
        if (!enabled) return
        val performed = view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        if (!performed) {
            composeHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    fun confirm() {
        if (!enabled) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        val performed = view.performHapticFeedback(constant)
        if (!performed) {
            composeHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    fun longPress() {
        if (!enabled) return
        composeHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }
}

@Composable
fun rememberRemoteHaptics(enabled: Boolean): RemoteHaptics {
    val view = LocalView.current
    val composeHaptic = LocalHapticFeedback.current
    return remember(enabled, view, composeHaptic) {
        RemoteHaptics(enabled = enabled, view = view, composeHaptic = composeHaptic)
    }
}
