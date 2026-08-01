package com.asmrplayer.ui.screens.video

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.asmrplayer.data.db.entity.MediaItemEntity
import com.asmrplayer.data.repository.MediaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class VideoPlayerUiState(
    val mediaItem: MediaItemEntity? = null,
    val isLoading: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class VideoPlayerViewModel @Inject constructor(
    private val repository: MediaRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(VideoPlayerUiState())
    val uiState: StateFlow<VideoPlayerUiState> = _uiState.asStateFlow()

    fun loadMedia(mediaId: String) {
        _uiState.value = VideoPlayerUiState(isLoading = true)
        viewModelScope.launch {
            try {
                val item = repository.getMediaById(mediaId)
                _uiState.value = VideoPlayerUiState(
                    mediaItem = item,
                    isLoading = false,
                    error = if (item == null) "メディアが見つかりません" else null
                )
            } catch (e: Exception) {
                _uiState.value = VideoPlayerUiState(
                    isLoading = false,
                    error = e.localizedMessage ?: "読み込みに失敗しました"
                )
            }
        }
    }
}
