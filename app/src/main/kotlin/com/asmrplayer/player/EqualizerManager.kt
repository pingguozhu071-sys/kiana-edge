package com.asmrplayer.player

import android.media.audiofx.Equalizer
import android.media.audiofx.BassBoost
import android.media.audiofx.Virtualizer
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EqualizerState(
    val isEnabled: Boolean = false,
    val presetIndex: Int = 0,
    val bandLevels: List<Int> = emptyList(),
    val bandFrequencies: List<String> = emptyList(),
    val bassBoost: Int = 0,
    val virtualizer: Int = 0
)

class EqualizerManager(private val player: ExoPlayer) {

    private val _state = MutableStateFlow(EqualizerState())
    val state: StateFlow<EqualizerState> = _state.asStateFlow()

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null

    // ASMR-optimized presets (band levels in mB, range -1500 to +1500)
    val presets = listOf(
        EqualizerPreset("Flat", shortArrayOf(0, 0, 0, 0, 0)),
        EqualizerPreset("Bass Boost", shortArrayOf(600, 400, 200, 0, 0)),
        EqualizerPreset("Vocal", shortArrayOf(-200, 0, 200, 400, 200)),
        EqualizerPreset("ASMR Soft", shortArrayOf(200, 300, 400, 300, 200)),
        EqualizerPreset("ASMR Deep", shortArrayOf(500, 400, 200, 100, 0)),
        EqualizerPreset("Sleep", shortArrayOf(-300, -200, 0, 100, 200))
    )

    data class EqualizerPreset(val name: String, val levels: ShortArray)

    fun init() {
        try {
            val sessionId = player.audioSessionId
            equalizer = Equalizer(0, sessionId).also { eq ->
                eq.enabled = true
                val numBands = eq.numberOfBands.toInt()
                val bandFreqs = mutableListOf<String>()
                val bandLevels = mutableListOf<Int>()

                for (i in 0 until numBands) {
                    val centerFreq = eq.getCenterFreq(i.toShort())
                    val freqHz = centerFreq / 1000
                    bandFreqs.add(formatFrequency(freqHz))
                    bandLevels.add(eq.getBandLevel(i.toShort()).toInt())
                }

                _state.value = _state.value.copy(
                    isEnabled = true,
                    bandFrequencies = bandFreqs,
                    bandLevels = bandLevels
                )
            }

            bassBoost = BassBoost(0, sessionId)
            virtualizer = Virtualizer(0, sessionId)
        } catch (e: Exception) {
            // If any audio effect failed to create, release the ones that
            // were already initialised to avoid resource leaks and leave
            // the manager in a consistent disabled state.
            release()
            _state.value = _state.value.copy(isEnabled = false)
        }
    }

    fun applyPreset(presetIndex: Int) {
        if (presetIndex !in presets.indices) return
        val preset = presets[presetIndex]

        equalizer?.let { eq ->
            try {
                val numBands = eq.numberOfBands.toInt()
                for (i in 0 until numBands) {
                    val level = if (i < preset.levels.size) preset.levels[i] else 0
                    eq.setBandLevel(i.toShort(), level)
                }

                val bandLevels = (0 until numBands).map { eq.getBandLevel(it.toShort()).toInt() }
                _state.value = _state.value.copy(
                    presetIndex = presetIndex,
                    bandLevels = bandLevels
                )
            } catch (e: Exception) {
                // Some devices may not support certain bands
            }
        }
    }

    fun setBandLevel(bandIndex: Int, level: Int) {
        equalizer?.let { eq ->
            try {
                eq.setBandLevel(bandIndex.toShort(), level.toShort())
                val currentLevels = _state.value.bandLevels.toMutableList()
                if (bandIndex in currentLevels.indices) {
                    currentLevels[bandIndex] = level
                    _state.value = _state.value.copy(bandLevels = currentLevels)
                }
            } catch (e: Exception) { }
        }
    }

    fun setBassBoost(strength: Int) {
        try {
            bassBoost?.setStrength(strength.coerceIn(0, 1000).toShort())
            bassBoost?.enabled = strength > 0
            _state.value = _state.value.copy(bassBoost = strength)
        } catch (e: Exception) { }
    }

    fun setVirtualizer(strength: Int) {
        try {
            virtualizer?.setStrength(strength.coerceIn(0, 1000).toShort())
            virtualizer?.enabled = strength > 0
            _state.value = _state.value.copy(virtualizer = strength)
        } catch (e: Exception) { }
    }

    fun setEnabled(enabled: Boolean) {
        equalizer?.enabled = enabled
        bassBoost?.enabled = enabled && _state.value.bassBoost > 0
        virtualizer?.enabled = enabled && _state.value.virtualizer > 0
        _state.value = _state.value.copy(isEnabled = enabled)
    }

    private fun formatFrequency(freqHz: Int): String {
        return if (freqHz >= 1000) {
            "${freqHz / 1000}kHz"
        } else {
            "${freqHz}Hz"
        }
    }

    fun release() {
        try {
            equalizer?.enabled = false
            equalizer?.release()
            bassBoost?.enabled = false
            bassBoost?.release()
            virtualizer?.enabled = false
            virtualizer?.release()
        } catch (e: Exception) { }
        equalizer = null
        bassBoost = null
        virtualizer = null
    }
}
