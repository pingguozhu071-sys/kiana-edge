package com.asmrplayer.ui.screens.playlists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.asmrplayer.data.db.entity.PlaylistEntity
import com.asmrplayer.data.repository.MediaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import android.database.sqlite.SQLiteConstraintException
import javax.inject.Inject

/**
 * State for the Playlists screen. [playlists] is sourced directly from the database so it
 * stays in sync after create / delete / add operations without manual refreshing.
 */
data class PlaylistsUiState(
    val playlists: List<PlaylistEntity> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class PlaylistsViewModel @Inject constructor(
    private val repository: MediaRepository
) : ViewModel() {

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    val uiState: StateFlow<PlaylistsUiState> = combine(
        repository.getAllPlaylists(),
        _isLoading,
        _error
    ) { playlists, isLoading, error ->
        PlaylistsUiState(
            playlists = playlists,
            isLoading = isLoading,
            error = error
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = PlaylistsUiState()
    )

    fun createPlaylist(name: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return

        viewModelScope.launch {
            _isLoading.value = true
            try {
                repository.createPlaylist(trimmed)
            } catch (e: SQLiteConstraintException) {
                _error.value = "同名のプレイリストが既に存在します"
            } catch (e: Exception) {
                _error.value = e.localizedMessage ?: "プレイリストの作成に失敗しました"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun deletePlaylist(id: String) {
        viewModelScope.launch {
            try {
                repository.deletePlaylist(id)
            } catch (e: Exception) {
                _error.value = e.localizedMessage ?: "プレイリストの削除に失敗しました"
            }
        }
    }

    fun addToPlaylist(playlistId: String, mediaItemId: String) {
        viewModelScope.launch {
            try {
                repository.addToPlaylist(playlistId, mediaItemId)
            } catch (e: Exception) {
                _error.value = e.localizedMessage ?: "プレイリストへの追加に失敗しました"
            }
        }
    }

    fun clearError() {
        _error.value = null
    }
}
