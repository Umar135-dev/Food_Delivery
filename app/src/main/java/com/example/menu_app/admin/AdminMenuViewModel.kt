package com.example.menu_app.admin

import android.app.Application
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.example.menu_app.R
import com.example.menu_app.data.MenuCategories
import com.example.menu_app.data.MenuItem
import com.example.menu_app.repository.MenuOfflineException
import com.example.menu_app.repository.MenuRepository
import com.google.firebase.firestore.ListenerRegistration

enum class MenuFilter(val label: Int) {
    ALL(R.string.admin_filter_all),
    AVAILABLE(R.string.admin_available),
    UNAVAILABLE(R.string.admin_unavailable),
    ARCHIVED(R.string.admin_archived);

    fun accepts(item: MenuItem): Boolean = when (this) {
        ALL -> !item.archived
        AVAILABLE -> !item.archived && item.available
        UNAVAILABLE -> !item.archived && !item.available
        ARCHIVED -> item.archived
    }
}

/** An item in the list, and whether a change to it is being saved. */
data class AdminMenuRow(val item: MenuItem, val saving: Boolean)

/** The live menu including archived items, shared by the dashboard and the menu screen. */
abstract class AdminMenuFeedViewModel(application: Application) : AdminViewModel(application) {

    private val menuRepository = MenuRepository()
    private var listener: ListenerRegistration? = null

    /** Null until the menu has loaded once. */
    protected var menu: List<MenuItem>? = null
        private set

    protected abstract fun onMenuChanged(error: String?)

    /** Shows a saved change at once; the live menu confirms it a moment later. */
    protected fun applySaved(item: MenuItem) {
        menu = menu?.map { if (it.id == item.id) item else it }
    }

    fun listenToMenu() {
        if (listener != null) return

        listener = menuRepository.listenMenu(includeArchived = true) { result ->
            result.onSuccess {
                menu = MenuCategories.sort(it)
                onMenuChanged(null)
            }.onFailure { error ->
                // Firestore ends a listener on errors, but keeps it alive while offline.
                val offline = error is MenuOfflineException
                if (!offline) stopListening()
                onMenuChanged(
                    text(if (offline) R.string.menu_offline_message else R.string.menu_error_message)
                )
            }
        }
    }

    private fun stopListening() {
        listener?.remove()
        listener = null
    }

    override fun onCleared() = stopListening()
}

class AdminMenuViewModel(application: Application) : AdminMenuFeedViewModel(application) {

    data class Content(
        val rows: List<AdminMenuRow>,
        val categories: List<String>,
        /** Changes when a different search or filter is shown, so the list returns to its top. */
        val view: Any
    )

    private var query = ""

    /** Items being saved, as they will be afterwards. */
    private val saving = mutableMapOf<String, MenuItem>()

    var filter = MenuFilter.ALL
        private set
    var category = MenuCategories.ALL
        private set

    private val _state = MutableLiveData<LoadState<Content>>(LoadState.Loading)
    val state: LiveData<LoadState<Content>> get() = _state

    override fun onMenuChanged(error: String?) {
        if (error != null && menu == null) _state.value = LoadState.Failed(error) else publish()
    }

    fun retry() {
        _state.value = LoadState.Loading
        listenToMenu()
    }

    fun search(text: String) {
        query = text
        publish()
    }

    fun show(filter: MenuFilter) {
        this.filter = filter
        publish()
    }

    fun showCategory(name: String) {
        category = name
        publish()
    }

    fun setAvailable(item: MenuItem, available: Boolean) = change(
        item, item.copy(available = available),
        if (available) R.string.admin_item_now_available else R.string.admin_item_now_unavailable
    ) { repository.updateItem(item.id, mapOf("available" to available), it) }

    fun archive(item: MenuItem) =
        change(
            item, item.copy(archived = true, available = false), R.string.admin_item_archived
        ) { repository.archiveItem(item.id, it) }

    fun restore(item: MenuItem) =
        change(item, item.copy(archived = false), R.string.admin_item_restored) { repository.restoreItem(item.id, it) }

    private fun change(
        item: MenuItem,
        after: MenuItem,
        message: Int,
        request: ((Result<Unit>) -> Unit) -> Unit
    ) {
        if (item.id in saving) return
        saving[item.id] = after
        publish()

        request { result ->
            saving.remove(item.id)
            result.onSuccess { applySaved(after) }
            publish()
            result.onSuccess { notify(text(message, item.name)) }.onFailure(::notifyFailure)
        }
    }

    private fun publish() {
        val items = menu ?: return
        val shown = items.filter(filter::accepts)
        val categories = MenuCategories.listFrom(shown)
        if (category !in categories) category = MenuCategories.ALL

        _state.value = LoadState.Ready(
            Content(
                rows = MenuCategories.filter(shown, category, query)
                    .map {
                        // The switch stays where the administrator put it while saving.
                        val after = saving[it.id]
                        AdminMenuRow(it.copy(available = (after ?: it).available), after != null)
                    },
                categories = categories,
                view = Triple(filter, category, query)
            )
        )
    }
}
