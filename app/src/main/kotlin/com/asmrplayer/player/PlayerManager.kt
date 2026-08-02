package com.asmrplayer.player

import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.asmrplayer.data.db.entity.MediaItemEntity
import com.asmrplayer.data.repository.MediaRepository
import com.asmrplayer.data.repository.SettingsRepository
import com.asmrplayer.util.Extensions.toMedia3Item
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

enum class RepeatMode { OFF, ONE, ALL }

data class PlayerUiState(
    val currentMediaItem: MediaItemEntity? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val isShuffleOn: Boolean = false,
    val queue: List<MediaItemEntity> = emptyList(),
    val currentIndex: Int = -1,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

class PlayerManager(
    private val player: ExoPlayer,
    private val repository: MediaRepository,
    private val settingsRepository: SettingsRepository,
    private val scope: CoroutineScope
) {
    var onMediaItemChanged: ((MediaItemEntity?) -> Unit)? = null

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var positionUpdateJob: Job? = null
    private var positionRestoreJob: Job? = null
    private var currentQueue: List<MediaItemEntity> = emptyList()
    private var currentIndex: Int = -1

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
            if (isPlaying) {
                startPositionUpdates()
            } else {
                stopPositionUpdates()
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            updatePosition()
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION ||
                reason == Player.DISCONTINUITY_REASON_SEEK
            ) {
                updateCurrentMediaItem()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        durationMs = player.duration.coerceAtLeast(0L)
                    )
                }
                Player.STATE_BUFFERING -> {
                    _uiState.value = _uiState.value.copy(isLoading = true)
                }
                Player.STATE_ENDED -> {
                    handlePlaybackEnded()
                }
                Player.STATE_IDLE -> {
                    _uiState.value = _uiState.value.copy(isLoading = false)
                }
            }
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            _uiState.value = _uiState.value.copy(
                errorMessage = error.localizedMessage ?: "Playback error",
                isLoading = false
            )
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            _uiState.value = _uiState.value.copy(playbackSpeed = playbackParameters.speed)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            val mode = when (repeatMode) {
                Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                else -> RepeatMode.OFF
            }
            _uiState.value = _uiState.value.copy(repeatMode = mode)
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _uiState.value = _uiState.value.copy(isShuffleOn = shuffleModeEnabled)
        }

        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            updateCurrentMediaItem()
        }
    }

    init {
        player.addListener(playerListener)
    }

    fun playMediaItem(item: MediaItemEntity) {
        playQueue(listOf(item), 0)
    }

    fun playQueue(items: List<MediaItemEntity>, startIndex: Int = 0) {
        if (items.isEmpty()) return

        currentQueue = items
        currentIndex = startIndex

        val media3Items = items.map { it.toMedia3Item() }
        player.setMediaItems(media3Items, startIndex, 0L)
        player.prepare()
        player.play()

        _uiState.value = _uiState.value.copy(
            queue = items,
            currentIndex = startIndex,
            currentMediaItem = items.getOrNull(startIndex)
        )

        // Restore saved position asynchronously. Cancel any previous
        // restoration to avoid a race condition where a stale coroutine
        // seeks the player to the wrong position after a new queue starts.
        // Play count increment is handled by onMediaItemTransition -> updateCurrentMediaItem.
        positionRestoreJob?.cancel()
        positionRestoreJob = scope.launch {
            val shouldContinue = settingsRepository.continuePlayback.first()
            if (shouldContinue) {
                val savedState = repository.getPlaybackState(items[startIndex].id)
                savedState?.let { state ->
                    withContext(Dispatchers.Main) {
                        val duration = player.duration
                        if (state.positionMs > 0 && (duration <= 0 || state.positionMs < duration)) {
                            player.seekTo(state.positionMs)
                        }
                        player.playbackParameters = PlaybackParameters(state.playbackSpeed.coerceAtLeast(0.25f))
                    }
                }
            }
            onMediaItemChanged?.invoke(items[startIndex])
        }
    }

    fun addToQueue(item: MediaItemEntity) {
        currentQueue = currentQueue + item
        player.addMediaItem(item.toMedia3Item())
        _uiState.value = _uiState.value.copy(queue = currentQueue)
    }

    fun playNext(item: MediaItemEntity) {
        val insertIndex = (currentIndex + 1).coerceIn(0, currentQueue.size)
        currentQueue = currentQueue.toMutableList().apply { add(insertIndex, item) }
        player.addMediaItem(insertIndex, item.toMedia3Item())
        _uiState.value = _uiState.value.copy(queue = currentQueue)
    }

    fun playAt(index: Int) {
        if (index < 0 || index >= currentQueue.size) return
        currentIndex = index
        player.seekToDefaultPosition(index)
        _uiState.value = _uiState.value.copy(currentIndex = index, currentMediaItem = currentQueue[index])
    }

    fun removeFromQueue(index: Int) {
        if (index < 0 || index >= currentQueue.size) return
        currentQueue = currentQueue.toMutableList().also { it.removeAt(index) }
        player.removeMediaItem(index)
        _uiState.value = _uiState.value.copy(queue = currentQueue)
    }

    fun moveQueueItem(from: Int, to: Int) {
        if (from !in currentQueue.indices || to !in currentQueue.indices) return
        currentQueue = currentQueue.toMutableList().apply {
            add(to, removeAt(from))
        }
        player.moveMediaItem(from, to)
        _uiState.value = _uiState.value.copy(queue = currentQueue)
    }

    fun togglePlayPause() {
        if (player.isPlaying) player.pause() else player.play()
    }

    fun seekTo(positionMs: Long) {
        player.seekTo(positionMs)
        _uiState.value = _uiState.value.copy(positionMs = positionMs)
    }

    fun seekBy(deltaMs: Long) {
        val newPosition = player.currentPosition + deltaMs
        val duration = player.duration
        val clampedPosition = if (duration > 0) {
            newPosition.coerceIn(0L, duration)
        } else {
            newPosition.coerceAtLeast(0L)
        }
        seekTo(clampedPosition)
    }

    fun setPlaybackSpeed(speed: Float) {
        player.playbackParameters = PlaybackParameters(speed.coerceIn(0.25f, 4.0f))
    }

    fun cycleRepeatMode() {
        val nextMode = when (_uiState.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        player.repeatMode = when (nextMode) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
        }
    }

    fun toggleShuffle() {
        player.shuffleModeEnabled = !player.shuffleModeEnabled
    }

    fun skipToNext() {
        if (player.hasNextMediaItem()) player.seekToNextMediaItem()
    }

    fun skipToPrevious() {
        if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem()
        else player.seekTo(0)
    }

    fun stop() {
        player.stop()
        stopPositionUpdates()
        positionRestoreJob?.cancel()
        positionRestoreJob = null
        currentQueue = emptyList()
        currentIndex = -1
        _uiState.value = PlayerUiState()
    }

    private fun handlePlaybackEnded() {
        if (_uiState.value.repeatMode == RepeatMode.ONE) {
            player.seekTo(0)
            player.play()
        } else if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            player.play()
        } else {
            // Save final position
            _uiState.value.currentMediaItem?.let { item ->
                scope.launch {
                    repository.savePlaybackState(item.id, 0L, player.playbackParameters.speed)
                }
            }
        }
    }

    private fun updateCurrentMediaItem() {
        val windowIndex = player.currentMediaItemIndex
        val item = currentQueue.getOrNull(windowIndex)
        currentIndex = windowIndex
        _uiState.value = _uiState.value.copy(
            currentMediaItem = item,
            currentIndex = windowIndex
        )
        if (item != null) {
            scope.launch { repository.incrementPlayCount(item.id) }
            onMediaItemChanged?.invoke(item)
        }
    }

    private fun startPositionUpdates() {
        positionUpdateJob?.cancel()
        positionUpdateJob = scope.launch {
            while (true) {
                updatePosition()
                delay(200)
            }
        }
    }

    private fun stopPositionUpdates() {
        positionUpdateJob?.cancel()
        positionUpdateJob = null
    }

    private fun updatePosition() {
        _uiState.value = _uiState.value.copy(
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = player.duration.coerceAtLeast(0L)
        )
    }

    fun saveState() {
        _uiState.value.currentMediaItem?.let { item ->
            scope.launch {
                repository.savePlaybackState(item.id, player.currentPosition, player.playbackParameters.speed)
            }
        }
    }

    fun release() {
        stopPositionUpdates()
        positionRestoreJob?.cancel()
        positionRestoreJob = null
        player.removeListener(playerListener)
    }
}
