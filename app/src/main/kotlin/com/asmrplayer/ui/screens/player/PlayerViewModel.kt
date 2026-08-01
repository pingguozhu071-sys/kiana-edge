package com.asmrplayer.ui.screens.player

import android.content.ComponentName
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.asmrplayer.data.repository.MediaRepository
import com.asmrplayer.data.repository.SettingsRepository
import com.asmrplayer.player.*
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlayerScreenUiState(
    val playerState: PlayerUiState = PlayerUiState(),
    val sleepTimerState: SleepTimerState = SleepTimerState(),
    val equalizerState: EqualizerState = EqualizerState(),
    val abLoopState: ABLoopState = ABLoopState(),
    val showSleepTimerDialog: Boolean = false,
    val showEqualizerPanel: Boolean = false,
    val showBookmarks: Boolean = false,
    val showSpeedControl: Boolean = false,
    val showQueue: Boolean = false,
    val bookmarks: List<com.asmrplayer.data.db.entity.BookmarkEntity> = emptyList(),
    val clips: List<com.asmrplayer.data.db.entity.ClipEntity> = emptyList()
)

@UnstableApi
@HiltViewModel
class PlayerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: MediaRepository,
    private val settingsRepository: SettingsRepository,
    private val playerManager: PlayerManager,
    private val sleepTimerManager: SleepTimerManager,
    private val equalizerManager: EqualizerManager,
    private val abLoopManager: ABLoopManager
) : ViewModel() {

    val uiState: StateFlow<PlayerScreenUiState> = combine(
        playerManager.uiState,
        sleepTimerManager.state,
        equalizerManager.state,
        abLoopManager.state
    ) { playerState, sleepState, eqState, abState ->
        PlayerScreenUiState(
            playerState = playerState,
            sleepTimerState = sleepState,
            equalizerState = eqState,
            abLoopState = abState
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        PlayerScreenUiState()
    )

    private val _dialogState = MutableStateFlow(PlayerScreenUiState())
    val dialogState: StateFlow<PlayerScreenUiState> = _dialogState.asStateFlow()

    val equalizerPresets = equalizerManager.presets

    init {
        equalizerManager.init()
        viewModelScope.launch {
            settingsRepository.equalizerPreset.collect { preset ->
                equalizerManager.applyPreset(preset)
            }
        }
    }

    fun togglePlayPause() = playerManager.togglePlayPause()
    fun seekTo(positionMs: Long) = playerManager.seekTo(positionMs)
    fun seekBy(deltaMs: Long) = playerManager.seekBy(deltaMs)
    fun skipToNext() = playerManager.skipToNext()
    fun skipToPrevious() = playerManager.skipToPrevious()
    fun setPlaybackSpeed(speed: Float) = playerManager.setPlaybackSpeed(speed)
    fun cycleRepeatMode() = playerManager.cycleRepeatMode()
    fun toggleShuffle() = playerManager.toggleShuffle()

    // Sleep timer
    fun setSleepTimer(durationMs: Long) {
        sleepTimerManager.start(durationMs)
        _dialogState.value = _dialogState.value.copy(showSleepTimerDialog = false)
    }

    fun cancelSleepTimer() {
        sleepTimerManager.cancel()
        _dialogState.value = _dialogState.value.copy(showSleepTimerDialog = false)
    }

    fun showSleepTimerDialog() {
        _dialogState.value = _dialogState.value.copy(showSleepTimerDialog = true)
    }

    fun dismissSleepTimerDialog() {
        _dialogState.value = _dialogState.value.copy(showSleepTimerDialog = false)
    }

    // Equalizer
    fun showEqualizerPanel() {
        _dialogState.value = _dialogState.value.copy(showEqualizerPanel = true)
    }

    fun dismissEqualizerPanel() {
        _dialogState.value = _dialogState.value.copy(showEqualizerPanel = false)
    }

    fun setEqualizerPreset(index: Int) {
        equalizerManager.applyPreset(index)
        viewModelScope.launch { settingsRepository.setEqualizerPreset(index) }
    }

    fun setBandLevel(bandIndex: Int, level: Int) {
        equalizerManager.setBandLevel(bandIndex, level)
    }

    fun setBassBoost(strength: Int) {
        equalizerManager.setBassBoost(strength)
    }

    fun setVirtualizer(strength: Int) {
        equalizerManager.setVirtualizer(strength)
    }

    fun toggleEqualizer(enabled: Boolean) {
        equalizerManager.setEnabled(enabled)
    }

    // A-B Loop
    fun setABLoopPointA() = abLoopManager.setPointA()
    fun setABLoopPointB() = abLoopManager.setPointB()
    fun toggleABLoop() = abLoopManager.toggle()
    fun resetABLoop() = abLoopManager.reset()

    // Bookmarks
    fun showBookmarks() {
        _dialogState.value = _dialogState.value.copy(showBookmarks = true)
        loadBookmarks()
    }

    fun dismissBookmarks() {
        _dialogState.value = _dialogState.value.copy(showBookmarks = false)
    }

    private fun loadBookmarks() {
        val currentItem = playerManager.uiState.value.currentMediaItem ?: return
        viewModelScope.launch {
            repository.getBookmarksForMedia(currentItem.id).collect { bookmarks ->
                _dialogState.value = _dialogState.value.copy(bookmarks = bookmarks)
            }
        }
    }

    fun addBookmark(label: String) {
        val currentItem = playerManager.uiState.value.currentMediaItem ?: return
        val position = playerManager.uiState.value.positionMs
        viewModelScope.launch {
            repository.addBookmark(currentItem.id, position, label)
        }
    }

    fun deleteBookmark(id: String) {
        viewModelScope.launch { repository.deleteBookmark(id) }
    }

    fun seekToBookmark(positionMs: Long) {
        seekTo(positionMs)
        dismissBookmarks()
    }

    // Clip
    fun createClip(title: String, startMs: Long, endMs: Long) {
        val currentItem = playerManager.uiState.value.currentMediaItem ?: return
        viewModelScope.launch {
            repository.createClip(currentItem.id, title, startMs, endMs)
        }
    }

    // Queue
    fun showQueue() {
        _dialogState.value = _dialogState.value.copy(showQueue = true)
    }

    fun dismissQueue() {
        _dialogState.value = _dialogState.value.copy(showQueue = false)
    }

    fun playQueueItem(index: Int) {
        playerManager.playAt(index)
        dismissQueue()
    }

    fun removeQueueItem(index: Int) {
        playerManager.removeFromQueue(index)
    }

    override fun onCleared() {
        super.onCleared()
        playerManager.saveState()
    }
}
