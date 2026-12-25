package com.example.menu_app.admin

import android.app.Application
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.example.menu_app.data.AdminAuditRecord
import com.example.menu_app.data.OrderStatus

class AdminDashboardViewModel(application: Application) : AdminMenuFeedViewModel(application) {

    data class MenuStats(val total: Int, val available: Int, val unavailable: Int)

    data class NewOrders(val count: Int, val hasMore: Boolean)

    /** A recent menu or category change with the item's current name. */
    data class Update(val record: AdminAuditRecord, val subject: String)

    private val _stats = MutableLiveData<LoadState<MenuStats>>(LoadState.Loading)
    val stats: LiveData<LoadState<MenuStats>> get() = _stats

    private val _categories = MutableLiveData<LoadState<Int>>(LoadState.Loading)
    val categories: LiveData<LoadState<Int>> get() = _categories

    private val _newOrders = MutableLiveData<LoadState<NewOrders>>(LoadState.Loading)
    val newOrders: LiveData<LoadState<NewOrders>> get() = _newOrders

    private val _updates = MutableLiveData<LoadState<List<Update>>>(LoadState.Loading)
    val updates: LiveData<LoadState<List<Update>>> get() = _updates

    private var records: List<AdminAuditRecord>? = null

    override fun onMenuChanged(error: String?) {
        val items = menu
        _stats.value = when {
            items != null -> {
                val onMenu = items.filter { !it.archived }
                val available = onMenu.count { it.available }
                LoadState.Ready(MenuStats(onMenu.size, available, onMenu.size - available))
            }
            else -> LoadState.Failed(error.orEmpty())
        }
        publishUpdates()
    }

    fun refresh() {
        listenToMenu()

        repository.getCategories { _categories.value = it.map { list -> list.size }.toState() }

        repository.getOrders(OrderStatus.PLACED, after = null, limit = ORDER_COUNT_LIMIT) { result ->
            _newOrders.value =
                result.map { NewOrders(it.orders.size, it.next != null) }.toState()
        }

        repository.getAudit(AUDIT_LIMIT) { result ->
            result.onSuccess {
                records = it.filter { record -> record.resourceType in MENU_TYPES }.take(SHOWN_UPDATES)
                publishUpdates()
            }.onFailure { _updates.value = LoadState.Failed(describe(it)) }
        }
    }

    private fun publishUpdates() {
        val shown = records ?: return
        val names = menu.orEmpty().associate { it.id to it.name }
        _updates.value = LoadState.Ready(shown.map { Update(it, names[it.resourceId] ?: it.resourceId) })
    }

    private fun <T> Result<T>.toState(): LoadState<T> =
        fold({ LoadState.Ready(it) }, { LoadState.Failed(describe(it)) })

    private companion object {
        /** The largest page the server allows; more than this shows as "50+". */
        const val ORDER_COUNT_LIMIT = 50
        const val AUDIT_LIMIT = 30
        const val SHOWN_UPDATES = 6
        val MENU_TYPES = setOf("menu", "category")
    }
}
