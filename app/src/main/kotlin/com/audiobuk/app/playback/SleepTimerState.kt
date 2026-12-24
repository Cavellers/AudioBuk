package com.audiobuk.app.playback

sealed interface SleepTimerState {
    data object Off : SleepTimerState
    data class Countdown(val remainingMs: Long) : SleepTimerState
    data object EndOfChapter : SleepTimerState

    val isActive: Boolean
        get() = this !is Off
}

object SleepTimerPresets {
    val durationsMinutes: List<Int> = listOf(5, 15, 30, 45, 60, 90)
    const val EXTEND_MS = 5 * 60_000L
}
