package com.example.menu_app.activities

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.menu_app.R
import com.example.menu_app.adapters.OrderAdapter
import com.example.menu_app.data.CartManager
import com.example.menu_app.data.OrderSummary
import com.example.menu_app.databinding.ActivityOrderHistoryBinding
import com.example.menu_app.databinding.DialogOrderDetailBinding
import com.example.menu_app.repository.MenuRepository
import com.example.menu_app.repository.OrderRepository
import com.example.menu_app.utils.applySystemBarInsets
import com.example.menu_app.utils.enableBrandEdgeToEdge
import com.example.menu_app.utils.formatOrderDate
import com.example.menu_app.utils.openHome
import com.example.menu_app.utils.show
import com.example.menu_app.utils.showLoading
import com.example.menu_app.utils.showMessage
import com.example.menu_app.utils.showOrderLines
import com.example.menu_app.utils.showOrderStatus
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class OrderHistoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOrderHistoryBinding
    private val orderRepository = OrderRepository()
    private val menuRepository = MenuRepository()
    private lateinit var adapter: OrderAdapter
    private var reordering = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableBrandEdgeToEdge()
        binding = ActivityOrderHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(bottomId = R.id.rvOrders)
        CartManager.init(applicationContext)

        binding.btnBack.setOnClickListener { finish() }

        adapter = OrderAdapter(onView = { showDetails(it) }) { reorder(it) }
        binding.rvOrders.layoutManager = LinearLayoutManager(this)
        binding.rvOrders.adapter = adapter
    }

    /** Also runs when the customer comes back, so a changed status is shown. */
    override fun onStart() {
        super.onStart()
        loadOrders()
    }

    private fun loadOrders() {
        if (adapter.itemCount == 0) binding.stateView.showLoading()
        orderRepository.getOrders { result ->
            if (isDestroyed) return@getOrders
            result.onSuccess { orders ->
                adapter.submitList(orders)
                binding.stateView.root.isVisible = false
                if (orders.isEmpty()) {
                    binding.stateView.showMessage(
                        R.string.orders_empty_title,
                        getString(R.string.orders_empty_message),
                        R.string.browse_menu
                    ) { openHome() }
                }
            }.onFailure {
                val message = OrderRepository.describe(it)
                if (adapter.itemCount > 0) {
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                } else {
                    binding.stateView.showMessage(
                        R.string.orders_error_title, message, R.string.menu_retry
                    ) { loadOrders() }
                }
            }
        }
    }

    /** Shows the saved snapshot, exactly as it was when the order was placed. */
    private fun showDetails(order: OrderSummary) {
        val view = DialogOrderDetailBinding.inflate(layoutInflater)

        view.tvDetailDate.text = formatOrderDate(order.createdAtMillis)
        view.tvDetailStatus.showOrderStatus(order.status)
        view.listItems.showOrderLines(order.items)
        view.tvNoItems.isVisible = order.items.isEmpty()
        view.priceSummary.root.isVisible = order.totals != null
        order.totals?.let { view.priceSummary.show(it) }

        val address = order.address?.takeIf { it.summary().isNotBlank() }
        view.tvDetailAddress.text = address
            ?.let { listOf(it.fullName, it.phone, it.summary()) }
            ?.filter { it.isNotBlank() }
            ?.joinToString("\n")
            ?: getString(R.string.orders_no_address)

        val notes = listOfNotNull(
            order.deliveryInstructions.takeIf { it.isNotBlank() }
                ?.let { getString(R.string.orders_instructions, it) },
            order.orderNotes.takeIf { it.isNotBlank() }
                ?.let { getString(R.string.orders_order_notes, it) }
        )
        view.tvDetailNotes.isVisible = notes.isNotEmpty()
        view.tvDetailNotes.text = notes.joinToString("\n")

        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.orders_dialog_title, order.displayNumber))
            .setView(view.root)
            .setPositiveButton(R.string.orders_close, null)
            .show()
    }

    /** Copies the old items into the cart using TODAY's prices and availability. */
    private fun reorder(order: OrderSummary) {
        // A second tap would add everything twice.
        if (reordering) return
        reordering = true

        val lines = order.items.filter { it.menuItemId.isNotBlank() && it.quantity > 0 }
        menuRepository.getItems(lines.map { it.menuItemId }) { result ->
            reordering = false
            if (isDestroyed) return@getItems
            result.onSuccess { menu ->
                val available = lines.filter { menu[it.menuItemId]?.available == true }
                available.forEach { CartManager.add(menu.getValue(it.menuItemId), it.quantity, it.note) }

                val skipped = order.items.size - available.size
                if (available.isEmpty()) {
                    Toast.makeText(this, R.string.orders_none_available, Toast.LENGTH_LONG).show()
                } else {
                    if (skipped > 0) {
                        val message = resources.getQuantityString(
                            R.plurals.orders_some_unavailable, skipped, skipped
                        )
                        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                    }
                    startActivity(Intent(this, CartActivity::class.java))
                }
            }.onFailure {
                Toast.makeText(this, OrderRepository.describe(it), Toast.LENGTH_LONG).show()
            }
        }
    }
}
