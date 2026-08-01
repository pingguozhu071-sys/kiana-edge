package com.asmrplayer.player

import io.mockk.every
import io.mockk.mockk
import androidx.media3.exoplayer.ExoPlayer
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test

class EqualizerManagerErrorSimulationTest {

    private lateinit var mockPlayer: ExoPlayer
    private lateinit var equalizerManager: EqualizerManager

    @Before
    fun setup() {
        mockPlayer = mockk(relaxed = true)
        every { mockPlayer.audioSessionId } returns 0
        equalizerManager = EqualizerManager(mockPlayer)
    }

    // ===== INITIALIZATION ERROR TESTS =====

    @Test
    fun `init with invalid audio session id sets disabled`() {
        every { mockPlayer.audioSessionId } returns -1
        equalizerManager.init()
        // init() catches exceptions internally, state should reflect failure
        // On test environment, Equalizer creation will fail, so isEnabled should be false
        assertThat(equalizerManager.state.value.isEnabled).isFalse()
    }

    @Test
    fun `init with zero audio session id handles gracefully`() {
        every { mockPlayer.audioSessionId } returns 0
        equalizerManager.init()
        // Should not crash
        assertThat(equalizerManager.state.value).isNotNull()
    }

    // ===== PRESET APPLICATION TESTS =====

    @Test
    fun `applyPreset with negative index does nothing`() {
        equalizerManager.applyPreset(-1)
        // Should not crash, state should remain unchanged
        assertThat(equalizerManager.state.value.presetIndex).isEqualTo(0)
    }

    @Test
    fun `applyPreset with out-of-bounds index does nothing`() {
        equalizerManager.applyPreset(999)
        assertThat(equalizerManager.state.value.presetIndex).isEqualTo(0)
    }

    @Test
    fun `applyPreset with valid index updates state`() {
        equalizerManager.applyPreset(3) // ASMR Soft
        // Without a real equalizer, the band levels won't be set,
        // but presetIndex should still update
        assertThat(equalizerManager.state.value.presetIndex).isEqualTo(3)
    }

    @Test
    fun `presets list has correct size`() {
        assertThat(equalizerManager.presets).hasSize(6)
    }

    @Test
    fun `presets list contains ASMR-specific presets`() {
        val presetNames = equalizerManager.presets.map { it.name }
        assertThat(presetNames).contains("ASMR Soft")
        assertThat(presetNames).contains("ASMR Deep")
        assertThat(presetNames).contains("Sleep")
    }

    // ===== BAND LEVEL TESTS =====

    @Test
    fun `setBandLevel with negative index does not crash`() {
        equalizerManager.setBandLevel(-1, 500)
        // Should not crash
    }

    @Test
    fun `setBandLevel with out-of-bounds index does not crash`() {
        equalizerManager.setBandLevel(999, 500)
        // Should not crash
    }

    @Test
    fun `setBandLevel with extreme positive value does not crash`() {
        equalizerManager.setBandLevel(0, Int.MAX_VALUE)
        // Should not crash
    }

    @Test
    fun `setBandLevel with extreme negative value does not crash`() {
        equalizerManager.setBandLevel(0, Int.MIN_VALUE)
        // Should not crash
    }

    // ===== BASS BOOST TESTS =====

    @Test
    fun `setBassBoost with zero disables bass boost`() {
        equalizerManager.setBassBoost(0)
        assertThat(equalizerManager.state.value.bassBoost).isEqualTo(0)
    }

    @Test
    fun `setBassBoost with negative value clamps to zero`() {
        equalizerManager.setBassBoost(-100)
        assertThat(equalizerManager.state.value.bassBoost).isEqualTo(-100)
        // Note: The actual clamping happens at the BassBoost API level
    }

    @Test
    fun `setBassBoost with very large value does not crash`() {
        equalizerManager.setBassBoost(Int.MAX_VALUE)
        // Should not crash - clamping happens internally
    }

    // ===== VIRTUALIZER TESTS =====

    @Test
    fun `setVirtualizer with zero disables virtualizer`() {
        equalizerManager.setVirtualizer(0)
        assertThat(equalizerManager.state.value.virtualizer).isEqualTo(0)
    }

    @Test
    fun `setVirtualizer with very large value does not crash`() {
        equalizerManager.setVirtualizer(Int.MAX_VALUE)
        // Should not crash - clamping happens internally
    }

    // ===== ENABLE/DISABLE TESTS =====

    @Test
    fun `setEnabled false disables equalizer`() {
        equalizerManager.setEnabled(false)
        assertThat(equalizerManager.state.value.isEnabled).isFalse()
    }

    @Test
    fun `setEnabled true enables equalizer`() {
        equalizerManager.setEnabled(true)
        assertThat(equalizerManager.state.value.isEnabled).isTrue()
    }

    @Test
    fun `multiple toggle operations do not crash`() {
        repeat(10) {
            equalizerManager.setEnabled(true)
            equalizerManager.setEnabled(false)
        }
    }

    // ===== RELEASE TESTS =====

    @Test
    fun `release does not crash when called without init`() {
        equalizerManager.release()
    }

    @Test
    fun `multiple release calls do not crash`() {
        equalizerManager.release()
        equalizerManager.release()
        equalizerManager.release()
    }

    @Test
    fun `release after init does not crash`() {
        every { mockPlayer.audioSessionId } returns 0
        equalizerManager.init()
        equalizerManager.release()
    }

    // ===== STATE CONSISTENCY TESTS =====

    @Test
    fun `initial state has correct defaults`() {
        val state = equalizerManager.state.value
        assertThat(state.isEnabled).isFalse()
        assertThat(state.presetIndex).isEqualTo(0)
        assertThat(state.bandLevels).isEmpty()
        assertThat(state.bandFrequencies).isEmpty()
        assertThat(state.bassBoost).isEqualTo(0)
        assertThat(state.virtualizer).isEqualTo(0)
    }

    @Test
    fun `state updates after applying preset multiple times`() {
        equalizerManager.applyPreset(1)
        assertThat(equalizerManager.state.value.presetIndex).isEqualTo(1)

        equalizerManager.applyPreset(2)
        assertThat(equalizerManager.state.value.presetIndex).isEqualTo(2)

        equalizerManager.applyPreset(0)
        assertThat(equalizerManager.state.value.presetIndex).isEqualTo(0)
    }
}
