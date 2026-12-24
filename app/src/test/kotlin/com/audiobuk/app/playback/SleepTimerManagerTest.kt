package com.audiobuk.app.playback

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
    fun countdownTicksDownAndInvokesExpiryCallback() = runTest {
        var expiredCount = 0
        val manager = SleepTimerManager(
            scope = backgroundScope,
            tickIntervalMs = 1_000L,
            onTimerExpired = { expiredCount++ },
        )

        manager.startCountdown(3_000L)
        assertEquals(SleepTimerState.Countdown(3_000L), manager.state.value)

        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(SleepTimerState.Countdown(2_000L), manager.state.value)
        assertEquals(0, expiredCount)

        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(SleepTimerState.Off, manager.state.value)
        assertEquals(1, expiredCount)
    }

    @Test
    fun extendCountdownAddsExtraDuration() = runTest {
        var expiredCount = 0
        val manager = SleepTimerManager(
            scope = backgroundScope,
            tickIntervalMs = 1_000L,
            onTimerExpired = { expiredCount++ },
        )

        manager.startCountdown(2_000L)
        advanceTimeBy(1_000L)
        runCurrent()
        manager.extendCountdown(3_000L)
        assertEquals(SleepTimerState.Countdown(4_000L), manager.state.value)

        advanceTimeBy(3_000L)
        runCurrent()
        assertEquals(0, expiredCount)

        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(1, expiredCount)
    }

    @Test
    fun cancelStopsCountdownWithoutTriggeringExpiry() = runTest {
        var expiredCount = 0
        val manager = SleepTimerManager(
            scope = backgroundScope,
            tickIntervalMs = 1_000L,
            onTimerExpired = { expiredCount++ },
        )

        manager.startCountdown(5_000L)
        advanceTimeBy(2_000L)
        runCurrent()
        manager.cancel()
        assertEquals(SleepTimerState.Off, manager.state.value)

        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(0, expiredCount)
    }

    @Test
    fun endOfChapterConsumesOnceAndResetsToOff() = runTest {
        val manager = SleepTimerManager(
            scope = backgroundScope,
            onTimerExpired = {},
        )

        assertFalse(manager.consumeEndOfChapterStop())
        manager.setEndOfChapter()
        assertEquals(SleepTimerState.EndOfChapter, manager.state.value)
        assertTrue(manager.consumeEndOfChapterStop())
        assertEquals(SleepTimerState.Off, manager.state.value)
        assertFalse(manager.consumeEndOfChapterStop())
    }
}
