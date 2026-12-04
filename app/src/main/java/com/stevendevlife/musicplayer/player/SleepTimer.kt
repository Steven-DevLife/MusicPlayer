package com.stevendevlife.musicplayer.player

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface SleepTimerState {
    data object Idle : SleepTimerState
    /** Arrêt à [endsAt] (horloge SystemClock.elapsedRealtime, millisecondes). */
    data class Timed(val endsAt: Long) : SleepTimerState
    data object EndOfTrack : SleepTimerState
}

class SleepTimer {

    private val _state = MutableStateFlow<SleepTimerState>(SleepTimerState.Idle)
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    fun startMinutes(minutes: Int) {
        _state.value = SleepTimerState.Timed(SystemClock.elapsedRealtime() + minutes * 60_000L)
    }

    fun startEndOfTrack() {
        _state.value = SleepTimerState.EndOfTrack
    }

    fun cancel() {
        _state.value = SleepTimerState.Idle
    }
}