package com.geminidesktop.android.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.geminidesktop.android.data.storage.SearchEngine
import com.geminidesktop.android.domain.model.SearchHit
import com.geminidesktop.android.domain.model.SearchScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SearchUiState(
    val query: String = "",
    val scope: SearchScope = SearchScope.ALL,
    val results: List<SearchHit> = emptyList(),
    val isSearching: Boolean = false
)

class SearchViewModel(
    private val searchEngine: SearchEngine
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    fun setQuery(query: String) {
        _uiState.update { it.copy(query = query) }
        scheduleSearch(query = query, scope = _uiState.value.scope, debounceMs = 180L)
    }

    fun setScope(scope: SearchScope) {
        if (_uiState.value.scope == scope) return
        _uiState.update { it.copy(scope = scope) }
        scheduleSearch(query = _uiState.value.query, scope = scope, debounceMs = 0L)
    }

    fun clear() {
        searchJob?.cancel()
        searchJob = null
        _uiState.update {
            it.copy(
                query = "",
                results = emptyList(),
                isSearching = false
            )
        }
    }

    private fun scheduleSearch(query: String, scope: SearchScope, debounceMs: Long) {
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(results = emptyList(), isSearching = false) }
            return
        }

        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true) }
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            try {
                val hits = withContext(Dispatchers.IO) {
                    searchEngine.search(query = trimmed, scope = scope)
                }
                _uiState.update { state ->
                    if (state.query.trim() == trimmed && state.scope == scope) {
                        state.copy(results = hits, isSearching = false)
                    } else {
                        state
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _uiState.update { it.copy(isSearching = false) }
            }
        }
    }

    companion object {
        fun factory(searchEngine: SearchEngine): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(SearchViewModel::class.java)) {
                        return SearchViewModel(searchEngine) as T
                    }
                    throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
    }
}
