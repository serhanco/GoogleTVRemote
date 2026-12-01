package com.serhandemirel.googletvremote.service

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SleepTimerState(
    val isActive: Boolean = false,
    val remainingSeconds: Long = 0L,
    val totalMinutes: Int = 0
)

/**
 * Pure coroutine-based sleep timer that counts down every second and triggers `onExpire`
 * when the timer reaches zero.
 */
class SleepTimerManager private constructor(
    private val scope: CoroutineScope,
    private val ownsScope: Boolean
) {
    constructor() : this(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        ownsScope = true
    )

    constructor(scope: CoroutineScope) : this(
        scope = scope,
        ownsScope = false
    )

    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    private var timerJob: Job? = null

    /**
     * Starts a new countdown for [minutes] minutes, cancelling any previous active timer.
     * Invokes [onExpire] once when the countdown reaches 0 and resets [state].
     */
    fun start(minutes: Int, onExpire: () -> Unit) {
        timerJob?.cancel()
        timerJob = null

        if (minutes <= 0) {
            _state.value = SleepTimerState()
            return
        }

        val totalSeconds = minutes * 60L
        _state.value = SleepTimerState(
            isActive = true,
            remainingSeconds = totalSeconds,
            totalMinutes = minutes
        )

        timerJob = scope.launch {
            var remaining = totalSeconds
            while (remaining > 0L) {
                delay(1_000L)
                remaining--
                if (remaining > 0L) {
                    _state.value = SleepTimerState(
                        isActive = true,
                        remainingSeconds = remaining,
                        totalMinutes = minutes
                    )
                }
            }
            _state.value = SleepTimerState()
            timerJob = null
            onExpire()
        }
    }

    /**
     * Cancels any active countdown and resets [state].
     */
    fun cancel() {
        timerJob?.cancel()
        timerJob = null
        _state.value = SleepTimerState()
    }

    /**
     * Cancels any active countdown and releases internal coroutine scope if owned.
     */
    fun close() {
        cancel()
        if (ownsScope) {
            scope.cancel()
        }
    }
}
