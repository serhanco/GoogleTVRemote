package com.serhandemirel.googletvremote.protocol

import com.serhandemirel.googletvremote.service.SleepTimerManager
import com.serhandemirel.googletvremote.service.SleepTimerState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SleepTimerManagerTest {

    @Test
    fun startCountsDownEverySecondAndInvokesOnExpire() = runTest {
        val manager = SleepTimerManager(this)
        var expireCount = 0

        manager.start(minutes = 1) { expireCount++ }
        assertEquals(SleepTimerState(isActive = true, remainingSeconds = 60L, totalMinutes = 1), manager.state.value)

        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(59L, manager.state.value.remainingSeconds)
        assertTrue(manager.state.value.isActive)
        assertEquals(0, expireCount)

        advanceTimeBy(58_000L)
        runCurrent()
        assertEquals(1L, manager.state.value.remainingSeconds)
        assertEquals(0, expireCount)

        advanceTimeBy(1_000L)
        runCurrent()
        assertFalse(manager.state.value.isActive)
        assertEquals(0L, manager.state.value.remainingSeconds)
        assertEquals(0, manager.state.value.totalMinutes)
        assertEquals(1, expireCount)
    }

    @Test
    fun cancelStopsCountdownAndPreventsExpireCallback() = runTest {
        val manager = SleepTimerManager(this)
        var expired = false

        manager.start(minutes = 2) { expired = true }
        advanceTimeBy(30_000L)
        runCurrent()
        assertEquals(90L, manager.state.value.remainingSeconds)

        manager.cancel()
        assertEquals(SleepTimerState(), manager.state.value)

        advanceTimeBy(120_000L)
        runCurrent()
        assertFalse(expired)
        assertFalse(manager.state.value.isActive)
    }

    @Test
    fun startingNewTimerCancelsPreviousTimer() = runTest {
        val manager = SleepTimerManager(this)
        var firstExpired = false
        var secondExpired = false

        manager.start(minutes = 1) { firstExpired = true }
        advanceTimeBy(30_000L)
        runCurrent()

        manager.start(minutes = 2) { secondExpired = true }
        assertEquals(120L, manager.state.value.remainingSeconds)
        assertEquals(2, manager.state.value.totalMinutes)

        advanceTimeBy(60_000L)
        runCurrent()
        assertFalse(firstExpired)
        assertFalse(secondExpired)
        assertEquals(60L, manager.state.value.remainingSeconds)

        advanceTimeBy(60_000L)
        runCurrent()
        assertFalse(firstExpired)
        assertTrue(secondExpired)
        assertFalse(manager.state.value.isActive)
    }
}
