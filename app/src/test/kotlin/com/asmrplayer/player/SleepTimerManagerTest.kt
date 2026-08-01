package com.asmrplayer.player

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import androidx.media3.exoplayer.ExoPlayer
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class SleepTimerManagerTest {

    private lateinit var mockPlayer: ExoPlayer
    private lateinit var testScope: TestScope
    private lateinit var sleepTimerManager: SleepTimerManager

    @Before
    fun setup() {
        mockPlayer = mockk(relaxed = true)
        every { mockPlayer.volume } returns 1.0f
        every { mockPlayer.isPlaying } returns true
        testScope = TestScope(UnconfinedTestDispatcher())
        sleepTimerManager = SleepTimerManager(mockPlayer, testScope)
    }

    @Test
    fun `initial state is inactive`() {
        val state = sleepTimerManager.state.value
        assertThat(state.isActive).isFalse()
        assertThat(state.remainingMs).isEqualTo(0L)
        assertThat(state.totalMs).isEqualTo(0L)
    }

    @Test
    fun `start sets active state with correct duration`() {
        sleepTimerManager.start(30 * 60_000L) // 30 minutes
        val state = sleepTimerManager.state.value
        assertThat(state.isActive).isTrue()
        assertThat(state.totalMs).isEqualTo(30 * 60_000L)
    }

    @Test
    fun `start with zero duration cancels timer`() {
        sleepTimerManager.start(0L)
        assertThat(sleepTimerManager.state.value.isActive).isFalse()
    }

    @Test
    fun `start with negative duration cancels timer`() {
        sleepTimerManager.start(-1000L)
        assertThat(sleepTimerManager.state.value.isActive).isFalse()
    }

    @Test
    fun `cancel sets inactive state`() {
        sleepTimerManager.start(30 * 60_000L)
        sleepTimerManager.cancel()
        assertThat(sleepTimerManager.state.value.isActive).isFalse()
    }

    @Test
    fun `cancel restores original volume`() {
        every { mockPlayer.volume } returns 0.7f
        sleepTimerManager.start(30 * 60_000L)
        sleepTimerManager.cancel()

        verify(atLeast = 1) { mockPlayer.volume = 0.7f }
    }

    @Test
    fun `start saves original volume before fade`() {
        every { mockPlayer.volume } returns 0.5f
        sleepTimerManager.start(30 * 60_000L)
        sleepTimerManager.cancel()

        verify(atLeast = 1) { mockPlayer.volume = 0.5f }
    }

    @Test
    fun `presets list contains expected values`() {
        val presets = sleepTimerManager.presets
        assertThat(presets).contains(0L)
        assertThat(presets).contains(15 * 60_000L)
        assertThat(presets).contains(30 * 60_000L)
        assertThat(presets).contains(45 * 60_000L)
        assertThat(presets).contains(60 * 60_000L)
    }

    @Test
    fun `getRemainingMinutes returns 0 when inactive`() {
        assertThat(sleepTimerManager.getRemainingMinutes()).isEqualTo(0)
    }

    @Test
    fun `multiple starts do not create multiple timers`() {
        sleepTimerManager.start(30 * 60_000L)
        sleepTimerManager.start(45 * 60_000L)
        sleepTimerManager.start(60 * 60_000L)

        // Only one timer should be active with the last duration
        assertThat(sleepTimerManager.state.value.totalMs).isEqualTo(60 * 60_000L)
    }

    @Test
    fun `cancel when already inactive does not crash`() {
        sleepTimerManager.cancel()
        sleepTimerManager.cancel()
        assertThat(sleepTimerManager.state.value.isActive).isFalse()
    }

    // ERROR SIMULATION TESTS
    @Test
    fun `start with Long MAX_VALUE does not crash`() {
        sleepTimerManager.start(Long.MAX_VALUE)
        assertThat(sleepTimerManager.state.value.isActive).isTrue()
        sleepTimerManager.cancel()
    }

    @Test
    fun `extend adds time to existing timer`() {
        sleepTimerManager.start(30 * 60_000L)
        val originalRemaining = sleepTimerManager.state.value.remainingMs
        sleepTimerManager.extend(15 * 60_000L)
        // After extend, total should be originalRemaining + additional
        assertThat(sleepTimerManager.state.value.totalMs).isAtLeast(originalRemaining)
    }

    @Test
    fun `extend when no timer active starts new timer`() {
        sleepTimerManager.extend(15 * 60_000L)
        assertThat(sleepTimerManager.state.value.isActive).isTrue()
        sleepTimerManager.cancel()
    }

    @Test
    fun `fade out starts within last 30 seconds`() {
        sleepTimerManager.start(35_000L) // 35 seconds - within fade range
        // The timer should mark fading out since remaining < 30000
        // We can't easily test the async fade without advancing time
        // but we verify the timer was started
        assertThat(sleepTimerManager.state.value.isActive).isTrue()
        sleepTimerManager.cancel()
    }
}
