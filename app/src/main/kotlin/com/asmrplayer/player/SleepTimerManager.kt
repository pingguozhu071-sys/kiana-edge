package com.asmrplayer.player

import android.os.Handler
import android.os.Looper
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SleepTimerState(
    val isActive: Boolean = false,
    val remainingMs: Long = 0L,
    val totalMs: Long = 0L,
    val isFadingOut: Boolean = false
)

class SleepTimerManager(
    private val player: ExoPlayer,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Main)
) {
    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    private var countdownJob: Job? = null
    private var fadeJob: Job? = null
    private var originalVolume: Float = 1.0f

    val presets = listOf(0L, 15 * 60_000L, 30 * 60_000L, 45 * 60_000L, 60 * 60_000L)

    fun start(durationMs: Long) {
        if (durationMs <= 0) {
            cancel()
            return
        }

        cancel()
        originalVolume = player.volume
        _state.value = SleepTimerState(
            isActive = true,
            remainingMs = durationMs,
            totalMs = durationMs,
            isFadingOut = false
        )

        countdownJob = scope.launch {
            val fadeDurationMs = 30_000L // Last 30 seconds fade out
            val fadeStartMs = durationMs - fadeDurationMs

            while (_state.value.isActive) {
                delay(500)
                val elapsed = _state.value.totalMs - _state.value.remainingMs + 500
                val remaining = durationMs - elapsed

                if (remaining <= 0) {
                    triggerSleep()
                    break
                }

                if (remaining <= fadeDurationMs && !_state.value.isFadingOut) {
                    _state.value = _state.value.copy(isFadingOut = true)
                    startFadeOut(remaining.coerceAtLeast(0))
                }

                _state.value = _state.value.copy(remainingMs = remaining.coerceAtLeast(0))
            }
        }
    }

    private fun startFadeOut(durationMs: Long) {
        fadeJob?.cancel()
        val steps = 50
        val stepDelay = durationMs / steps
        val volumeStep = originalVolume / steps

        fadeJob = scope.launch {
            for (i in 1..steps) {
                val targetVolume = (originalVolume - volumeStep * i).coerceAtLeast(0f)
                player.volume = targetVolume
                delay(stepDelay)
            }
        }
    }

    fun extend(additionalMs: Long) {
        val currentRemaining = _state.value.remainingMs
        val newTotal = currentRemaining + additionalMs
        start(newTotal)
    }

    fun cancel() {
        countdownJob?.cancel()
        fadeJob?.cancel()
        // Only restore volume if a timer was actually active; otherwise we
        // would overwrite the user's chosen volume with the stale default.
        if (_state.value.isActive) {
            player.volume = originalVolume
        }
        _state.value = SleepTimerState()
    }

    private fun triggerSleep() {
        player.pause()
        player.volume = originalVolume
        countdownJob?.cancel()
        fadeJob?.cancel()
        _state.value = SleepTimerState()
    }

    fun getRemainingMinutes(): Int {
        return (_state.value.remainingMs / 60_000L).toInt()
    }
}
