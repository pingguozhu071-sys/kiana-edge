package com.asmrplayer.player

import io.mockk.every
import io.mockk.mockk
import androidx.media3.exoplayer.ExoPlayer
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class ABLoopManagerTest {

    private lateinit var mockPlayer: ExoPlayer
    private lateinit var testScope: TestScope
    private lateinit var abLoopManager: ABLoopManager

    @Before
    fun setup() {
        mockPlayer = mockk(relaxed = true)
        every { mockPlayer.currentPosition } returns 0L
        every { mockPlayer.duration } returns 300_000L
        testScope = TestScope(UnconfinedTestDispatcher())
        abLoopManager = ABLoopManager(mockPlayer, testScope)
    }

    @Test
    fun `initial state has no active loop`() {
        val state = abLoopManager.state.value
        assertThat(state.isActive).isFalse()
        assertThat(state.pointA).isEqualTo(0L)
        assertThat(state.pointB).isEqualTo(0L)
    }

    @Test
    fun `setPointA sets point A to current position`() {
        every { mockPlayer.currentPosition } returns 50_000L
        abLoopManager.setPointA()
        assertThat(abLoopManager.state.value.pointA).isEqualTo(50_000L)
    }

    @Test
    fun `setPointB sets point B to current position`() {
        every { mockPlayer.currentPosition } returns 150_000L
        abLoopManager.setPointB()
        assertThat(abLoopManager.state.value.pointB).isEqualTo(150_000L)
    }

    @Test
    fun `setting both points activates loop`() {
        every { mockPlayer.currentPosition } returns 50_000L
        abLoopManager.setPointA()

        every { mockPlayer.currentPosition } returns 150_000L
        abLoopManager.setPointB()

        assertThat(abLoopManager.state.value.isActive).isTrue()
    }

    @Test
    fun `setPointB with position before A swaps points`() {
        every { mockPlayer.currentPosition } returns 100_000L
        abLoopManager.setPointA()

        abLoopManager.setPointB(30_000L) // B before A

        assertThat(abLoopManager.state.value.pointA).isEqualTo(30_000L)
        assertThat(abLoopManager.state.value.pointB).isEqualTo(100_000L)
    }

    @Test
    fun `setLoopRange with valid range activates loop`() {
        abLoopManager.setLoopRange(10_000L, 60_000L)
        assertThat(abLoopManager.state.value.isActive).isTrue()
        assertThat(abLoopManager.state.value.pointA).isEqualTo(10_000L)
        assertThat(abLoopManager.state.value.pointB).isEqualTo(60_000L)
    }

    @Test
    fun `setLoopRange with invalid range does not activate`() {
        abLoopManager.setLoopRange(60_000L, 10_000L) // start > end
        assertThat(abLoopManager.state.value.isActive).isFalse()
    }

    @Test
    fun `deactivate stops active loop`() {
        abLoopManager.setLoopRange(10_000L, 60_000L)
        assertThat(abLoopManager.state.value.isActive).isTrue()

        abLoopManager.deactivate()
        assertThat(abLoopManager.state.value.isActive).isFalse()
    }

    @Test
    fun `reset clears all points`() {
        abLoopManager.setLoopRange(10_000L, 60_000L)
        abLoopManager.reset()

        assertThat(abLoopManager.state.value.isActive).isFalse()
        assertThat(abLoopManager.state.value.pointA).isEqualTo(0L)
        assertThat(abLoopManager.state.value.pointB).isEqualTo(0L)
    }

    @Test
    fun `toggle activates when points are set and inactive`() {
        abLoopManager.setLoopRange(10_000L, 60_000L)
        abLoopManager.deactivate()

        abLoopManager.toggle()
        assertThat(abLoopManager.state.value.isActive).isTrue()
    }

    @Test
    fun `toggle deactivates when active`() {
        abLoopManager.setLoopRange(10_000L, 60_000L)
        assertThat(abLoopManager.state.value.isActive).isTrue()

        abLoopManager.toggle()
        assertThat(abLoopManager.state.value.isActive).isFalse()
    }

    @Test
    fun `toggle does nothing when no points set`() {
        abLoopManager.toggle()
        assertThat(abLoopManager.state.value.isActive).isFalse()
    }

    // ERROR SIMULATION TESTS
    @Test
    fun `setLoopRange with equal start and end does not activate`() {
        abLoopManager.setLoopRange(50_000L, 50_000L)
        assertThat(abLoopManager.state.value.isActive).isFalse()
    }

    @Test
    fun `setLoopRange with zero end does not activate`() {
        abLoopManager.setLoopRange(0L, 0L)
        assertThat(abLoopManager.state.value.isActive).isFalse()
    }

    @Test
    fun `setPointA with negative position handled gracefully`() {
        every { mockPlayer.currentPosition } returns -100L
        abLoopManager.setPointA()
        // Should not crash
        assertThat(abLoopManager.state.value.pointA).isEqualTo(-100L)
    }

    @Test
    fun `multiple resets do not crash`() {
        abLoopManager.reset()
        abLoopManager.reset()
        abLoopManager.reset()
        assertThat(abLoopManager.state.value.isActive).isFalse()
    }

    @Test
    fun `multiple toggles toggle state correctly`() {
        abLoopManager.setLoopRange(10_000L, 60_000L)
        assertThat(abLoopManager.state.value.isActive).isTrue()

        abLoopManager.toggle()
        assertThat(abLoopManager.state.value.isActive).isFalse()

        abLoopManager.toggle()
        assertThat(abLoopManager.state.value.isActive).isTrue()
    }
}
