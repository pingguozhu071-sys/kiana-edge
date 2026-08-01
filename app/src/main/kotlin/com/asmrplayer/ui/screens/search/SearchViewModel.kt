package com.asmrplayer.ui.screens.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.asmrplayer.data.db.entity.MediaItemEntity
import com.asmrplayer.data.repository.MediaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Immutable state rendered by the Search screen. [results] is updated through a debounced
 * pipeline so the UI only re-queries the database after the user pauses typing.
 */
data class SearchUiState(
    val query: String = "",
    val results: List<MediaItemEntity> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val error: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repository: MediaRepository
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _recentSearches = MutableStateFlow<List<String>>(emptyList())
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    /**
     * Debounced, de-duplicated query pipeline. A blank query short-circuits to an empty
     * result list so the screen can show its idle / recent-search state without hitting the DB.
     */
    private val results: Flow<List<MediaItemEntity>> = _query
        .debounce(SEARCH_DEBOUNCE_MS)
        .distinctUntilChanged()
        .flatMapLatest { query ->
            if (query.isBlank()) {
                flowOf(emptyList())
            } else {
                repository.searchMedia(query).catch { e ->
                    _error.value = e.localizedMessage ?: "検索中にエラーが発生しました"
                    emit(emptyList())
                }
            }
        }

    val uiState: StateFlow<SearchUiState> = combine(
        _query,
        results,
        _recentSearches,
        _error
    ) { query, results, recentSearches, error ->
        SearchUiState(
            query = query,
            results = results,
            recentSearches = recentSearches,
            error = error
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SearchUiState()
    )

    /** Called on every keystroke. Clears any previous error so the UI does not get stuck. */
    fun updateQuery(query: String) {
        _error.value = null
        _query.value = query
    }

    /** Called when the user submits the query (IME search action). Records a recent search. */
    fun onSearchSubmitted(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        recordRecentSearch(trimmed)
    }

    /** Restores a previous query from the recent-searches list and re-runs it. */
    fun selectRecentSearch(query: String) {
        _error.value = null
        _query.value = query
        recordRecentSearch(query)
    }

    fun removeRecentSearch(query: String) {
        _recentSearches.update { current -> current.filter { it != query } }
    }

    fun clearRecentSearches() {
        _recentSearches.value = emptyList()
    }

    fun clearError() {
        _error.value = null
    }

    fun toggleFavorite(item: MediaItemEntity) {
        viewModelScope.launch {
            try {
                repository.toggleFavorite(item.id, !item.isFavorite)
            } catch (e: Exception) {
                _error.value = e.localizedMessage ?: "お気に入りの更新に失敗しました"
            }
        }
    }

    private fun recordRecentSearch(query: String) {
        _recentSearches.update { current ->
            (listOf(query) + current.filter { it != query }).take(MAX_RECENT_SEARCHES)
        }
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 300L
        private const val MAX_RECENT_SEARCHES = 10
    }
}
