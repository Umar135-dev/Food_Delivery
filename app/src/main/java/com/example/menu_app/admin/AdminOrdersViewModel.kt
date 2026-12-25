package com.example.menu_app.admin

import android.app.Application
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.example.menu_app.R
import com.example.menu_app.data.AdminOrder
import com.example.menu_app.data.OrderStatus

class AdminOrdersViewModel(application: Application) : AdminViewModel(application) {

    data class Content(
        /** Loaded orders that match the search. */
        val orders: List<AdminOrder>,
        val hasMore: Boolean,
        val searching: Boolean,
        /** Changes when a different search or status is shown, so the list returns to its top. */
        val view: Any
    )

    /** Null shows every status. */
    var status: String? = null
        private set

    private var query = ""
    private var loaded: List<AdminOrder> = emptyList()
    private var next: String? = null

    /** Raised on every reload, so late answers for an older filter are ignored. */
    private var generation = 0

    private val _state = MutableLiveData<LoadState<Content>>(LoadState.Loading)
    val state: LiveData<LoadState<Content>> get() = _state

    private val _loadingMore = MutableLiveData(false)
    val loadingMore: LiveData<Boolean> get() = _loadingMore

    fun reload() {
        val current = ++generation
        _loadingMore.value = false
        if (_state.value !is LoadState.Ready) _state.value = LoadState.Loading

        repository.getOrders(status, after = null) { result ->
            if (current != generation) return@getOrders
            result.onSuccess {
                loaded = it.orders
                next = it.next
                publish()
            }.onFailure { _state.value = LoadState.Failed(describe(it)) }
        }
    }

    fun loadMore() {
        val after = next ?: return
        if (_loadingMore.value == true) return
        val current = generation
        _loadingMore.value = true

        repository.getOrders(status, after) { result ->
            if (current != generation) return@getOrders
            _loadingMore.value = false
            result.onSuccess {
                loaded = (loaded + it.orders).distinctBy { order -> order.uid to order.orderId }
                next = it.next
                publish()
            }.onFailure(::notifyFailure)
        }
    }

    fun show(status: String?) {
        if (status == this.status) return
        this.status = status
        _state.value = LoadState.Loading
        reload()
    }

    fun search(text: String) {
        query = text.trim().removePrefix("#")
        if (_state.value is LoadState.Ready) publish()
    }

    private fun publish() {
        _state.value = LoadState.Ready(
            Content(
                orders = loaded.filter {
                    query.isEmpty() ||
                            it.displayOrderId.contains(query, ignoreCase = true) ||
                            it.customerName.contains(query, ignoreCase = true)
                },
                hasMore = next != null,
                searching = query.isNotEmpty(),
                view = status to query
            )
        )
    }
}

class AdminOrderDetailViewModel(application: Application) : AdminViewModel(application) {

    private val _state = MutableLiveData<LoadState<AdminOrder>>()
    val state: LiveData<LoadState<AdminOrder>> get() = _state

    private val _saving = MutableLiveData(false)
    val saving: LiveData<Boolean> get() = _saving

    fun load(uid: String, orderId: String) {
        if (_state.value !is LoadState.Ready) _state.value = LoadState.Loading

        repository.getOrder(uid, orderId) { result ->
            _state.value = result.fold(
                { LoadState.Ready(it) },
                { LoadState.Failed(describe(it)) }
            )
        }
    }

    fun setStatus(order: AdminOrder, status: String) {
        if (_saving.value == true) return
        _saving.value = true

        repository.setOrderStatus(order.uid, order.orderId, status) { result ->
            _saving.value = false
            result.onSuccess {
                _state.value = LoadState.Ready(it)
                notify(text(R.string.admin_order_updated, OrderStatus.label(it.status)))
            }.onFailure {
                notifyFailure(it)
                // Someone else may have moved the order on; show where it is now.
                load(order.uid, order.orderId)
            }
        }
    }
}
