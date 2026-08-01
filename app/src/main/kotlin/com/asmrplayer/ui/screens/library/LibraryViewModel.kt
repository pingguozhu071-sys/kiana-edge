package com.asmrplayer.ui.screens.library

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.asmrplayer.data.db.entity.MediaItemEntity
import com.asmrplayer.data.repository.MediaRepository
import com.asmrplayer.player.PlayerManager
import com.asmrplayer.util.FileScanner
import com.asmrplayer.util.MetadataExtractor
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class SortMode { TITLE, DATE_ADDED, RECENTLY_PLAYED }

data class LibraryUiState(
    val mediaItems: List<MediaItemEntity> = emptyList(),
    val isLoading: Boolean = false,
    val isImporting: Boolean = false,
    val importProgress: Int = 0,
    val importTotal: Int = 0,
    val error: String? = null
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: MediaRepository,
    private val playerManager: PlayerManager
) : ViewModel() {

    private val _sortMode = MutableStateFlow(SortMode.TITLE)

    val uiState: StateFlow<LibraryUiState> = combine(
        repository.getAllMedia(),
        _sortMode
    ) { items, sortMode ->
        val sorted = when (sortMode) {
            SortMode.TITLE -> items.sortedBy { it.title.lowercase() }
            SortMode.DATE_ADDED -> items.sortedByDescending { it.createdAt }
            SortMode.RECENTLY_PLAYED -> items.sortedByDescending { it.lastPlayedAt }
        }
        LibraryUiState(mediaItems = sorted)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        LibraryUiState()
    )

    private val _importState = MutableStateFlow(LibraryUiState())
    val importState: StateFlow<LibraryUiState> = _importState.asStateFlow()

    fun setSortMode(mode: SortMode) {
        _sortMode.value = mode
    }

    fun importFolder(folderUri: Uri) {
        viewModelScope.launch {
            _importState.value = _importState.value.copy(isImporting = true)

            try {
                val scannedFiles = withContext(Dispatchers.IO) {
                    FileScanner.scanDirectory(
                        context = context,
                        treeUri = folderUri
                    )
                }

                if (scannedFiles.isEmpty()) {
                    _importState.value = _importState.value.copy(
                        isImporting = false,
                        error = "対応する音声ファイルが見つかりませんでした"
                    )
                    return@launch
                }

                val entities = scannedFiles.map { file ->
                    val entity = FileScanner.scannedFileToEntity(file)
                    MetadataExtractor.enrichMediaItem(context, entity)
                }

                repository.insertMediaList(entities)

                _importState.value = _importState.value.copy(
                    isImporting = false,
                    importProgress = entities.size,
                    importTotal = entities.size
                )
            } catch (e: Exception) {
                _importState.value = _importState.value.copy(
                    isImporting = false,
                    error = e.localizedMessage ?: "インポートに失敗しました"
                )
            }
        }
    }

    fun playMedia(item: MediaItemEntity) {
        viewModelScope.launch {
            val allItems = repository.getAllMedia().first()
            val audioItems = allItems.filter { it.mediaType == com.asmrplayer.data.db.entity.MediaType.AUDIO }
            val index = audioItems.indexOfFirst { it.id == item.id }
            if (index >= 0) {
                playerManager.playQueue(audioItems, index)
            } else {
                playerManager.playMediaItem(item)
            }
        }
    }

    fun addToQueue(item: MediaItemEntity) {
        playerManager.addToQueue(item)
    }

    fun toggleFavorite(item: MediaItemEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(item.id, !item.isFavorite)
        }
    }

    fun deleteMedia(item: MediaItemEntity) {
        viewModelScope.launch {
            repository.deleteMedia(item)
        }
    }
}
