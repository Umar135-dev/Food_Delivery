package com.example.menu_app.admin

import android.app.Application
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.example.menu_app.R
import com.example.menu_app.data.AdminCategory

class AdminCategoriesViewModel(application: Application) : AdminViewModel(application) {

    private val _state = MutableLiveData<LoadState<List<AdminCategory>>>(LoadState.Loading)
    val state: LiveData<LoadState<List<AdminCategory>>> get() = _state

    private val _saving = MutableLiveData(false)
    val saving: LiveData<Boolean> get() = _saving

    fun load(onFinished: () -> Unit = {}) {
        if (_state.value !is LoadState.Ready) _state.value = LoadState.Loading

        repository.getCategories { result ->
            result.onSuccess { _state.value = LoadState.Ready(it) }.onFailure {
                val message = describe(it)
                if (_state.value is LoadState.Ready) notify(message)
                else _state.value = LoadState.Failed(message)
            }
            onFinished()
        }
    }

    fun create(name: String) =
        change(text(R.string.admin_category_added, name)) { repository.createCategory(name, it) }

    fun rename(category: AdminCategory, newName: String) =
        change(text(R.string.admin_category_saved, newName)) {
            repository.renameCategory(category.name, newName, it)
        }

    fun setActive(category: AdminCategory, active: Boolean) = change(
        text(
            if (active) R.string.admin_category_opened else R.string.admin_category_closed,
            category.name
        )
    ) { repository.setCategoryActive(category.name, active, it) }

    fun delete(category: AdminCategory) =
        change(text(R.string.admin_category_deleted, category.name)) {
            repository.deleteCategory(category.name, it)
        }

    private fun change(message: String, request: ((Result<Unit>) -> Unit) -> Unit) {
        if (_saving.value == true) return
        _saving.value = true

        request { result ->
            result.onSuccess { notify(message) }.onFailure(::notifyFailure)
            // Buttons stay off until the list shows the new state.
            load { _saving.value = false }
        }
    }
}
