package com.serhandemirel.googletvremote.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.serhandemirel.googletvremote.ui.model.RemoteControlMode
import com.serhandemirel.googletvremote.ui.model.RemoteKeyAction
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun ModeTogglePill(
    mode: RemoteControlMode,
    haptics: RemoteHaptics,
    onModeChange: (RemoteControlMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.height(38.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            ModeSegment(
                label = "D-Pad",
                icon = Icons.Rounded.Gamepad,
                selected = mode == RemoteControlMode.DPAD,
                onClick = {
                    if (mode != RemoteControlMode.DPAD) {
                        haptics.tick()
                        onModeChange(RemoteControlMode.DPAD)
                    }
                }
            )
            ModeSegment(
                label = "Touchpad",
                icon = Icons.Rounded.TouchApp,
                selected = mode == RemoteControlMode.TOUCHPAD,
                onClick = {
                    if (mode != RemoteControlMode.TOUCHPAD) {
                        haptics.tick()
                        onModeChange(RemoteControlMode.TOUCHPAD)
                    }
                }
            )
        }
    }
}

@Composable
private fun ModeSegment(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        animationSpec = tween(140),
        label = "modeSegmentBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(140),
        label = "modeSegmentContent"
    )

    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor
        )
    }
}

@Composable
fun ErgonomicDPad(
    haptics: RemoteHaptics,
    onKeyShort: (RemoteKeyAction) -> Unit,
    onKeyLongStart: (RemoteKeyAction) -> Unit,
    onKeyLongEnd: (RemoteKeyAction) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        // Outer circular ring container
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Up
                DPadDirectionButton(
                    icon = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = "Up",
                    action = RemoteKeyAction.DPAD_UP,
                    haptics = haptics,
                    onKeyShort = onKeyShort,
                    onKeyLongStart = onKeyLongStart,
                    onKeyLongEnd = onKeyLongEnd,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                        .size(width = 88.dp, height = 64.dp)
                )

                // Down
                DPadDirectionButton(
                    icon = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Down",
                    action = RemoteKeyAction.DPAD_DOWN,
                    haptics = haptics,
                    onKeyShort = onKeyShort,
                    onKeyLongStart = onKeyLongStart,
                    onKeyLongEnd = onKeyLongEnd,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                        .size(width = 88.dp, height = 64.dp)
                )

                // Left
                DPadDirectionButton(
                    icon = Icons.Rounded.KeyboardArrowLeft,
                    contentDescription = "Left",
                    action = RemoteKeyAction.DPAD_LEFT,
                    haptics = haptics,
                    onKeyShort = onKeyShort,
                    onKeyLongStart = onKeyLongStart,
                    onKeyLongEnd = onKeyLongEnd,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 8.dp)
                        .size(width = 64.dp, height = 88.dp)
                )

                // Right
                DPadDirectionButton(
                    icon = Icons.Rounded.KeyboardArrowRight,
                    contentDescription = "Right",
                    action = RemoteKeyAction.DPAD_RIGHT,
                    haptics = haptics,
                    onKeyShort = onKeyShort,
                    onKeyLongStart = onKeyLongStart,
                    onKeyLongEnd = onKeyLongEnd,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 8.dp)
                        .size(width = 64.dp, height = 88.dp)
                )

                // Elevated center OK button
                HoldableRemoteButton(
                    onShortPress = { onKeyShort(RemoteKeyAction.DPAD_CENTER) },
                    onLongPressStart = { onKeyLongStart(RemoteKeyAction.DPAD_CENTER) },
                    onLongPressEnd = { onKeyLongEnd(RemoteKeyAction.DPAD_CENTER) },
                    haptics = haptics,
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    pressedColor = MaterialTheme.colorScheme.primaryContainer,
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                    confirmHapticOnTap = true,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(96.dp)
                ) {
                    Text(
                        text = "OK",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun DPadDirectionButton(
    icon: ImageVector,
    contentDescription: String,
    action: RemoteKeyAction,
    haptics: RemoteHaptics,
    onKeyShort: (RemoteKeyAction) -> Unit,
    onKeyLongStart: (RemoteKeyAction) -> Unit,
    onKeyLongEnd: (RemoteKeyAction) -> Unit,
    modifier: Modifier = Modifier
) {
    HoldableRemoteButton(
        onShortPress = { onKeyShort(action) },
        onLongPressStart = { onKeyLongStart(action) },
        onLongPressEnd = { onKeyLongEnd(action) },
        haptics = haptics,
        shape = RoundedCornerShape(24.dp),
        containerColor = Color.Transparent,
        pressedColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        borderColor = Color.Transparent,
        modifier = modifier
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(34.dp)
        )
    }
}

@Composable
fun TouchpadSurface(
    haptics: RemoteHaptics,
    onKeyShort: (RemoteKeyAction) -> Unit,
    onKeyLongStart: (RemoteKeyAction) -> Unit,
    onKeyLongEnd: (RemoteKeyAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val swipeStepPx = with(density) { 42.dp.toPx() }
    val tapSlopPx = with(density) { 14.dp.toPx() }
    val edgeThresholdPx = with(density) { 28.dp.toPx() }

    val currentShort by rememberUpdatedState(onKeyShort)
    val currentLongStart by rememberUpdatedState(onKeyLongStart)
    val currentLongEnd by rememberUpdatedState(onKeyLongEnd)
    val currentHaptics by rememberUpdatedState(haptics)

    var lastGestureLabel by remember { mutableStateOf<String?>(null) }
    var isHoldingLong by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            if (isHoldingLong) {
                isHoldingLong = false
                currentLongEnd(RemoteKeyAction.DPAD_CENTER)
            }
        }
    }

    val dotColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(swipeStepPx, tapSlopPx) {
                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    val startPos = firstDown.position
                    val startedAtLeftEdge = startPos.x <= edgeThresholdPx
                    var maxPointerCount = 1
                    var accumX = 0f
                    var accumY = 0f
                    var totalMoved = 0f
                    var swiped = false
                    var longPressed = false

                    val holdJob: Job = scope.launch {
                        delay(360L)
                        if (!swiped && totalMoved < tapSlopPx && maxPointerCount == 1) {
                            longPressed = true
                            isHoldingLong = true
                            lastGestureLabel = "Hold OK"
                            currentHaptics.longPress()
                            currentLongStart(RemoteKeyAction.DPAD_CENTER)
                        }
                    }

                    var lastPos = startPos
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressedPointers = event.changes.count { it.pressed }
                        if (pressedPointers > maxPointerCount) {
                            maxPointerCount = pressedPointers
                            holdJob.cancel()
                        }

                        if (event.type == PointerEventType.Move && pressedPointers == 1 && !longPressed) {
                            val currentPos = event.changes.first().position
                            val dx = currentPos.x - lastPos.x
                            val dy = currentPos.y - lastPos.y
                            lastPos = currentPos
                            accumX += dx
                            accumY += dy
                            totalMoved += abs(dx) + abs(dy)

                            if (totalMoved > tapSlopPx) {
                                holdJob.cancel()
                            }

                            // Edge swipe from left -> Back
                            if (startedAtLeftEdge && !swiped && accumX > swipeStepPx * 1.4f && abs(accumX) > abs(accumY) * 1.5f) {
                                swiped = true
                                lastGestureLabel = "Back"
                                currentHaptics.tap()
                                currentShort(RemoteKeyAction.BACK)
                                accumX = 0f
                                accumY = 0f
                            } else if (abs(accumX) >= swipeStepPx || abs(accumY) >= swipeStepPx) {
                                swiped = true
                                if (abs(accumX) > abs(accumY)) {
                                    val action = if (accumX > 0f) {
                                        lastGestureLabel = "Right"
                                        RemoteKeyAction.DPAD_RIGHT
                                    } else {
                                        lastGestureLabel = "Left"
                                        RemoteKeyAction.DPAD_LEFT
                                    }
                                    currentHaptics.tick()
                                    currentShort(action)
                                } else {
                                    val action = if (accumY > 0f) {
                                        lastGestureLabel = "Down"
                                        RemoteKeyAction.DPAD_DOWN
                                    } else {
                                        lastGestureLabel = "Up"
                                        RemoteKeyAction.DPAD_UP
                                    }
                                    currentHaptics.tick()
                                    currentShort(action)
                                }
                                accumX = 0f
                                accumY = 0f
                            }
                        }

                        if (pressedPointers == 0) {
                            break
                        }
                    }

                    holdJob.cancel()
                    if (longPressed) {
                        isHoldingLong = false
                        currentLongEnd(RemoteKeyAction.DPAD_CENTER)
                    } else if (!swiped && totalMoved < tapSlopPx) {
                        if (maxPointerCount >= 2) {
                            lastGestureLabel = "Back"
                            currentHaptics.tap()
                            currentShort(RemoteKeyAction.BACK)
                        } else {
                            lastGestureLabel = "OK"
                            currentHaptics.confirm()
                            currentShort(RemoteKeyAction.DPAD_CENTER)
                        }
                    }
                }
            },
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Subtle dot grid for tactile depth on OLED
            Canvas(modifier = Modifier.fillMaxSize()) {
                val spacing = 24.dp.toPx()
                val radius = 1.4.dp.toPx()
                var y = spacing
                while (y < size.height - spacing / 2) {
                    var x = spacing
                    while (x < size.width - spacing / 2) {
                        drawCircle(
                            color = dotColor,
                            radius = radius,
                            center = Offset(x, y)
                        )
                        x += spacing
                    }
                    y += spacing
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp, start = 16.dp, end = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (lastGestureLabel != null) {
                    Text(
                        text = lastGestureLabel!!,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = "Swipe to navigate  •  Tap OK  •  2-finger tap Back",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                )
            }
        }
    }
}
