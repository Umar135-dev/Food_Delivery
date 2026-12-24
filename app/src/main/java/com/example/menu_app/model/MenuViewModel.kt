package com.example.menu_app.model

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.example.menu_app.data.MenuCategories
import com.example.menu_app.data.MenuItem
import com.example.menu_app.repository.MenuOfflineException
import com.example.menu_app.repository.MenuRepository
import com.google.firebase.firestore.ListenerRegistration

sealed interface MenuUiState {
    data object Loading : MenuUiState
    data class Error(val offline: Boolean) : MenuUiState
    data class Content(
        /** Items matching the current category and search. */
        val items: List<MenuItem>,
        val categories: List<String>,
        /** True when the restaurant has no items at all, rather than no search matches. */
        val menuIsEmpty: Boolean
    ) : MenuUiState
}

/** Live Firestore menu, filtered by category and search text. */
class MenuViewModel : ViewModel() {

    private val repository = MenuRepository()
    private var listener: ListenerRegistration? = null

    /** Null until the first successful load. */
    private var menu: List<MenuItem>? = null
    private var searchQuery = ""

    var selectedCategory = MenuCategories.ALL
        private set

    private val _state = MutableLiveData<MenuUiState>(MenuUiState.Loading)
    val state: LiveData<MenuUiState> get() = _state

    /** Starts live updates, or restarts them if Firestore ended the previous listener. */
    fun startListening() {
        if (listener != null) return
        if (menu == null) _state.value = MenuUiState.Loading

        listener = repository.listenMenu { result ->
            result.onSuccess { items ->
                menu = MenuCategories.sort(items)
                publish()
            }.onFailure { error ->
                val offline = error is MenuOfflineException
                // Firestore ends a listener on errors, but keeps it alive while offline.
                if (!offline) stopListening()
                if (menu == null) _state.value = MenuUiState.Error(offline)
            }
        }
    }

    fun retry() {
        stopListening()
        startListening()
    }

    fun setSearchQuery(query: String) {
        searchQuery = query
        publish()
    }

    fun setCategory(category: String) {
        selectedCategory = category
        publish()
    }

    private fun publish() {
        val items = menu ?: return
        val categories = MenuCategories.listFrom(items)
        if (selectedCategory !in categories) selectedCategory = MenuCategories.ALL

        _state.value = MenuUiState.Content(
            items = MenuCategories.filter(items, selectedCategory, searchQuery),
            categories = categories,
            menuIsEmpty = items.isEmpty()
        )
    }

    private fun stopListening() {
        listener?.remove()
        listener = null
    }

    override fun onCleared() {
        stopListening()
    }
}
