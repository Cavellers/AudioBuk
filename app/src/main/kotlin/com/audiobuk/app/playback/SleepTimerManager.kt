package com.audiobuk.app.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class SleepTimerManager(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val tickIntervalMs: Long = 1_000L,
    private val onTimerExpired: () -> Unit,
) {
    private val _state = MutableStateFlow<SleepTimerState>(SleepTimerState.Off)
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    private var countdownJob: Job? = null

    fun startCountdown(durationMs: Long) {
        if (durationMs <= 0L) {
            cancel()
            return
        }
        countdownJob?.cancel()
        _state.value = SleepTimerState.Countdown(durationMs)
        countdownJob = scope.launch {
            var remaining = durationMs
            while (isActive && remaining > 0L) {
                val step = minOf(tickIntervalMs, remaining)
                delay(step)
                remaining -= step
                if (remaining > 0L) {
                    _state.value = SleepTimerState.Countdown(remaining)
                }
            }
            if (isActive) {
                _state.value = SleepTimerState.Off
                onTimerExpired()
            }
        }
    }

    fun extendCountdown(extraMs: Long = SleepTimerPresets.EXTEND_MS) {
        val current = _state.value
        if (current is SleepTimerState.Countdown) {
            startCountdown(current.remainingMs + extraMs)
        } else {
            startCountdown(extraMs)
        }
    }

    fun setEndOfChapter() {
        countdownJob?.cancel()
        countdownJob = null
        _state.value = SleepTimerState.EndOfChapter
    }

    fun consumeEndOfChapterStop(): Boolean {
        if (_state.value is SleepTimerState.EndOfChapter) {
            _state.value = SleepTimerState.Off
            return true
        }
        return false
    }

    fun cancel() {
        countdownJob?.cancel()
        countdownJob = null
        _state.value = SleepTimerState.Off
    }
}
