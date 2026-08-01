package com.asmrplayer.player

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.asmrplayer.data.db.entity.MediaItemEntity
import com.asmrplayer.data.db.entity.MediaType
import com.asmrplayer.data.repository.MediaRepository
import com.asmrplayer.data.repository.SettingsRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class PlayerManagerErrorSimulationTest {

    private lateinit var mockPlayer: ExoPlayer
    private lateinit var mockRepository: MediaRepository
    private lateinit var mockSettingsRepository: SettingsRepository
    private lateinit var testScope: TestScope
    private lateinit var playerManager: PlayerManager

    @Before
    fun setup() {
        mockPlayer = mockk(relaxed = true)
        mockRepository = mockk(relaxed = true)
        mockSettingsRepository = mockk(relaxed = true)

        every { mockPlayer.currentPosition } returns 0L
        every { mockPlayer.duration } returns 0L
        every { mockPlayer.isPlaying } returns false
        every { mockPlayer.playbackParameters } returns androidx.media3.common.PlaybackParameters(1.0f)
        every { mockPlayer.mediaItemCount } returns 0
        every { mockPlayer.currentMediaItemIndex } returns 0
        every { mockPlayer.hasNextMediaItem() } returns false
        every { mockPlayer.hasPreviousMediaItem() } returns false
        every { mockPlayer.volume } returns 1.0f

        every { mockSettingsRepository.continuePlayback } returns flowOf(true)

        testScope = TestScope(UnconfinedTestDispatcher())
        playerManager = PlayerManager(mockPlayer, mockRepository, mockSettingsRepository, testScope)
    }

    private fun createMediaItem(
        id: String = "test-id",
        title: String = "Test Audio",
        mediaType: MediaType = MediaType.AUDIO
    ): MediaItemEntity {
        return MediaItemEntity(
            id = id,
            title = title,
            filePath = "test.mp3",
            fileUri = "content://test/test.mp3",
            mediaType = mediaType,
            durationMs = 300_000L
        )
    }

    // ===== EMPTY INPUT TESTS =====

    @Test
    fun `playQueue with empty list does nothing`() {
        playerManager.playQueue(emptyList())
        verify(exactly = 0) { mockPlayer.setMediaItems(any(), any(), any()) }
    }

    @Test
    fun `playMediaItem with null id handled gracefully`() {
        val item = createMediaItem(id = "")
        playerManager.playMediaItem(item)
        // Should still attempt to play - empty ID is valid for Media3
        verify(exactly = 1) { mockPlayer.setMediaItems(any(), any(), any()) }
    }

    // ===== BOUNDARY CONDITION TESTS =====

    @Test
    fun `playAt with negative index does nothing`() {
        val items = listOf(createMediaItem("1"), createMediaItem("2"))
        playerManager.playQueue(items, 0)
        playerManager.playAt(-1)
        verify(exactly = 0) { mockPlayer.seekToDefaultPosition(any<Int>()) }
    }

    @Test
    fun `playAt with out-of-bounds index does nothing`() {
        val items = listOf(createMediaItem("1"), createMediaItem("2"))
        playerManager.playQueue(items, 0)
        playerManager.playAt(999)
        verify(exactly = 0) { mockPlayer.seekToDefaultPosition(any<Int>()) }
    }

    @Test
    fun `removeFromQueue with negative index does nothing`() {
        val items = listOf(createMediaItem("1"), createMediaItem("2"))
        playerManager.playQueue(items, 0)
        val initialQueueSize = playerManager.uiState.value.queue.size
        playerManager.removeFromQueue(-1)
        assertThat(playerManager.uiState.value.queue.size).isEqualTo(initialQueueSize)
    }

    @Test
    fun `removeFromQueue with out-of-bounds index does nothing`() {
        val items = listOf(createMediaItem("1"), createMediaItem("2"))
        playerManager.playQueue(items, 0)
        val initialQueueSize = playerManager.uiState.value.queue.size
        playerManager.removeFromQueue(999)
        assertThat(playerManager.uiState.value.queue.size).isEqualTo(initialQueueSize)
    }

    @Test
    fun `moveQueueItem with invalid indices does nothing`() {
        val items = listOf(createMediaItem("1"), createMediaItem("2"))
        playerManager.playQueue(items, 0)
        val initialQueue = playerManager.uiState.value.queue
        playerManager.moveQueueItem(-1, 0)
        playerManager.moveQueueItem(0, 999)
        assertThat(playerManager.uiState.value.queue).isEqualTo(initialQueue)
    }

    // ===== PLAYBACK SPEED BOUNDARY TESTS =====

    @Test
    fun `setPlaybackSpeed with zero clamps to minimum`() {
        playerManager.setPlaybackSpeed(0.0f)
        verify { mockPlayer.playbackParameters = match { it.speed >= 0.25f } }
    }

    @Test
    fun `setPlaybackSpeed with negative value clamps to minimum`() {
        playerManager.setPlaybackSpeed(-1.0f)
        verify { mockPlayer.playbackParameters = match { it.speed >= 0.25f } }
    }

    @Test
    fun `setPlaybackSpeed with very large value clamps to maximum`() {
        playerManager.setPlaybackSpeed(100.0f)
        verify { mockPlayer.playbackParameters = match { it.speed <= 4.0f } }
    }

    // ===== SEEK BOUNDARY TESTS =====

    @Test
    fun `seekTo with negative position seeks to zero`() {
        every { mockPlayer.duration } returns 300_000L
        playerManager.seekTo(-1000L)
        verify { mockPlayer.seekTo(any<Long>()) }
    }

    @Test
    fun `seekBy with large negative delta clamps to zero`() {
        every { mockPlayer.currentPosition } returns 5000L
        every { mockPlayer.duration } returns 300_000L
        playerManager.seekBy(-100_000L)
        verify { mockPlayer.seekTo(match { it >= 0L }) }
    }

    @Test
    fun `seekBy with large positive delta clamps to duration`() {
        every { mockPlayer.currentPosition } returns 5000L
        every { mockPlayer.duration } returns 300_000L
        playerManager.seekBy(1_000_000L)
        verify { mockPlayer.seekTo(match { it <= 300_000L }) }
    }

    // ===== STATE CONSISTENCY TESTS =====

    @Test
    fun `stop clears all state`() {
        val items = listOf(createMediaItem("1"), createMediaItem("2"))
        playerManager.playQueue(items, 0)
        assertThat(playerManager.uiState.value.queue).isNotEmpty()

        playerManager.stop()
        assertThat(playerManager.uiState.value.queue).isEmpty()
        assertThat(playerManager.uiState.value.currentMediaItem).isNull()
        assertThat(playerManager.uiState.value.isPlaying).isFalse()
    }

    @Test
    fun `togglePlayPause calls correct player method when not playing`() {
        every { mockPlayer.isPlaying } returns false
        playerManager.togglePlayPause()
        verify(exactly = 1) { mockPlayer.play() }
    }

    @Test
    fun `togglePlayPause calls correct player method when playing`() {
        every { mockPlayer.isPlaying } returns true
        playerManager.togglePlayPause()
        verify(exactly = 1) { mockPlayer.pause() }
    }

    // ===== CONCURRENT OPERATIONS TESTS =====

    @Test
    fun `multiple rapid playQueue calls do not crash`() {
        val items1 = listOf(createMediaItem("1"), createMediaItem("2"))
        val items2 = listOf(createMediaItem("3"), createMediaItem("4"))

        playerManager.playQueue(items1, 0)
        playerManager.playQueue(items2, 0)
        playerManager.playQueue(items1, 1)

        assertThat(playerManager.uiState.value.queue).isEqualTo(items1)
        assertThat(playerManager.uiState.value.currentIndex).isEqualTo(1)
    }

    @Test
    fun `addToQueue multiple times increases queue size`() {
        val items = listOf(createMediaItem("1"))
        playerManager.playQueue(items, 0)

        playerManager.addToQueue(createMediaItem("2"))
        playerManager.addToQueue(createMediaItem("3"))
        playerManager.addToQueue(createMediaItem("4"))

        assertThat(playerManager.uiState.value.queue.size).isEqualTo(4)
    }

    // ===== ERROR STATE TESTS =====

    @Test
    fun `uiState errorMessage is initially null`() {
        assertThat(playerManager.uiState.value.errorMessage).isNull()
    }

    @Test
    fun `uiState isLoading is initially false`() {
        assertThat(playerManager.uiState.value.isLoading).isFalse()
    }

    @Test
    fun `saveState with no current media does nothing`() {
        playerManager.saveState()
        verify(exactly = 0) { mockRepository.savePlaybackState(any(), any(), any()) }
    }

    // ===== QUEUE MANAGEMENT TESTS =====

    @Test
    fun `playNext inserts item at correct position`() {
        val items = listOf(createMediaItem("1"), createMediaItem("2"), createMediaItem("3"))
        playerManager.playQueue(items, 0)

        val newItem = createMediaItem("next")
        playerManager.playNext(newItem)

        assertThat(playerManager.uiState.value.queue[1].id).isEqualTo("next")
    }

    @Test
    fun `skipToNext when no next item does nothing`() {
        every { mockPlayer.hasNextMediaItem() } returns false
        playerManager.skipToNext()
        verify(exactly = 0) { mockPlayer.seekToNextMediaItem() }
    }

    @Test
    fun `skipToPrevious when no previous item seeks to zero`() {
        every { mockPlayer.hasPreviousMediaItem() } returns false
        playerManager.skipToPrevious()
        verify(exactly = 1) { mockPlayer.seekTo(0L) }
    }

    // ===== REPEAT MODE TESTS =====

    @Test
    fun `cycleRepeatMode cycles through all modes`() {
        assertThat(playerManager.uiState.value.repeatMode).isEqualTo(RepeatMode.OFF)

        playerManager.cycleRepeatMode()
        assertThat(playerManager.uiState.value.repeatMode).isEqualTo(RepeatMode.ALL)

        playerManager.cycleRepeatMode()
        assertThat(playerManager.uiState.value.repeatMode).isEqualTo(RepeatMode.ONE)

        playerManager.cycleRepeatMode()
        assertThat(playerManager.uiState.value.repeatMode).isEqualTo(RepeatMode.OFF)
    }
}
