package com.serhandemirel.googletvremote.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Tactile remote button that supports both short tap (SHORT) and press-and-hold
 * (START_LONG / END_LONG) with guaranteed END_LONG delivery on cancel or disposal.
 */
@Composable
fun HoldableRemoteButton(
    onShortPress: () -> Unit,
    onLongPressStart: (() -> Unit)? = null,
    onLongPressEnd: (() -> Unit)? = null,
    haptics: RemoteHaptics,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.large,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    pressedColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    holdThresholdMs: Long = 260L,
    confirmHapticOnTap: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val scope = rememberCoroutineScope()
    val currentShortPress by rememberUpdatedState(onShortPress)
    val currentLongStart by rememberUpdatedState(onLongPressStart)
    val currentLongEnd by rememberUpdatedState(onLongPressEnd)
    val currentHaptics by rememberUpdatedState(haptics)

    var isPressed by remember { mutableStateOf(false) }
    var isHoldingLong by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            if (isHoldingLong) {
                isHoldingLong = false
                currentLongEnd?.invoke()
            }
        }
    }

    val animatedBg by animateColorAsState(
        targetValue = if (isPressed) pressedColor else containerColor,
        animationSpec = tween(durationMillis = 90),
        label = "holdableButtonBg"
    )

    Surface(
        modifier = modifier.pointerInput(holdThresholdMs) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                isPressed = true
                var longStarted = false
                var holdJob: Job? = null

                if (currentLongStart != null) {
                    holdJob = scope.launch {
                        delay(holdThresholdMs)
                        longStarted = true
                        isHoldingLong = true
                        currentHaptics.longPress()
                        currentLongStart?.invoke()
                    }
                }

                val up = waitForUpOrCancellation()
                holdJob?.cancel()
                isPressed = false

                if (longStarted) {
                    isHoldingLong = false
                    currentLongEnd?.invoke()
                } else if (up != null) {
                    if (confirmHapticOnTap) {
                        currentHaptics.confirm()
                    } else {
                        currentHaptics.tap()
                    }
                    currentShortPress()
                }
            }
        },
        shape = shape,
        color = animatedBg,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Box(contentAlignment = Alignment.Center, content = content)
    }
}
