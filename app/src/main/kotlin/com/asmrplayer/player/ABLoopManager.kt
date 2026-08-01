package com.asmrplayer.player

import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ABLoopState(
    val isActive: Boolean = false,
    val pointA: Long = 0L,
    val pointB: Long = 0L,
    val isSettingA: Boolean = false,
    val isSettingB: Boolean = false
)

class ABLoopManager(
    private val player: ExoPlayer,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Main)
) {
    private val _state = MutableStateFlow(ABLoopState())
    val state: StateFlow<ABLoopState> = _state.asStateFlow()

    private var loopJob: Job? = null

    fun startSettingPointA() {
        _state.value = _state.value.copy(isSettingA = true, isSettingB = false)
    }

    fun startSettingPointB() {
        _state.value = _state.value.copy(isSettingA = false, isSettingB = true)
    }

    fun setPointA(positionMs: Long? = null) {
        val pos = positionMs ?: player.currentPosition
        val currentB = _state.value.pointB
        val a = if (currentB > 0 && pos > currentB) currentB else pos
        val b = if (currentB > 0 && pos > currentB) pos else currentB

        _state.value = _state.value.copy(
            pointA = a,
            pointB = b,
            isSettingA = false
        )

        if (_state.value.pointB > 0) {
            activate()
        }
    }

    fun setPointB(positionMs: Long? = null) {
        val pos = positionMs ?: player.currentPosition
        val currentA = _state.value.pointA

        if (currentA > 0 && pos < currentA) {
            // Swap if B is before A
            _state.value = _state.value.copy(
                pointA = pos,
                pointB = currentA,
                isSettingB = false
            )
        } else {
            _state.value = _state.value.copy(
                pointB = pos,
                isSettingB = false
            )
        }

        if (_state.value.pointA >= 0 && _state.value.pointB > 0) {
            activate()
        }
    }

    private fun activate() {
        if (_state.value.pointA >= _state.value.pointB) return

        _state.value = _state.value.copy(isActive = true)
        player.seekTo(_state.value.pointA)

        loopJob?.cancel()
        loopJob = scope.launch {
            while (_state.value.isActive) {
                val current = player.currentPosition
                if (current >= _state.value.pointB) {
                    player.seekTo(_state.value.pointA)
                }
                delay(100)
            }
        }
    }

    fun toggle() {
        if (_state.value.isActive) {
            deactivate()
        } else if (_state.value.pointA >= 0 && _state.value.pointB > 0) {
            activate()
        }
    }

    fun deactivate() {
        loopJob?.cancel()
        loopJob = null
        _state.value = _state.value.copy(isActive = false)
    }

    fun reset() {
        loopJob?.cancel()
        loopJob = null
        _state.value = ABLoopState()
    }

    fun setLoopRange(startMs: Long, endMs: Long) {
        if (startMs >= endMs) return
        _state.value = ABLoopState(
            isActive = true,
            pointA = startMs,
            pointB = endMs
        )
        activate()
    }
}
