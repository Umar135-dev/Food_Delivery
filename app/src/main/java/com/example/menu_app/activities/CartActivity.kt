package com.example.menu_app.activities

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.menu_app.R
import com.example.menu_app.adapters.CartAdapter
import com.example.menu_app.data.CartManager
import com.example.menu_app.data.OrderTotals
import com.example.menu_app.databinding.ActivityCartBinding
import com.example.menu_app.repository.MenuRepository
import com.example.menu_app.repository.OrderRepository
import com.example.menu_app.utils.Money
import com.example.menu_app.utils.PriceEstimator
import com.example.menu_app.utils.applySystemBarInsets
import com.example.menu_app.utils.enableBrandEdgeToEdge
import com.example.menu_app.utils.openHome
import com.example.menu_app.utils.show
import com.example.menu_app.utils.showMessage

class CartActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCartBinding
    private val menuRepository = MenuRepository()
    private val orderRepository = OrderRepository()
    private lateinit var adapter: CartAdapter

    /** Counts price requests, so a slow answer for an older cart is ignored. */
    private var quoteNumber = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableBrandEdgeToEdge()
        binding = ActivityCartBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(bottomId = R.id.bottomBar)
        CartManager.init(applicationContext)

        binding.btnBack.setOnClickListener { finish() }

        adapter = CartAdapter(
            onPlus = { item ->
                if (item.quantity >= item.maxQuantity) {
                    Toast.makeText(
                        this, getString(R.string.max_per_order, item.maxQuantity), Toast.LENGTH_SHORT
                    ).show()
                } else {
                    CartManager.setQuantity(item.menuItemId, item.quantity + 1)
                    refresh()
                }
            },
            onMinus = { item ->
                CartManager.removeOne(item.menuItemId)
                refresh()
            },
            onDelete = { item ->
                CartManager.remove(item.menuItemId)
                refresh()
            }
        )
        binding.rvCart.layoutManager = LinearLayoutManager(this)
        binding.rvCart.adapter = adapter

        binding.btnCheckout.setOnClickListener {
            if (CartManager.getItems().any { !it.available }) {
                Toast.makeText(this, R.string.cart_remove_unavailable, Toast.LENGTH_LONG).show()
            } else {
                startActivity(Intent(this, CheckoutActivity::class.java))
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
        val ids = CartManager.getItems().map { it.menuItemId }
        if (ids.isEmpty()) return
        menuRepository.getItems(ids) { result ->
            if (isDestroyed) return@getItems
            result.onSuccess { menu ->
                CartManager.updateFromMenu(menu)
                refresh()
            }.onFailure {
                val message = getString(R.string.cart_menu_failed, OrderRepository.describe(it))
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun refresh() {
        val items = CartManager.getItems()
        val available = items.filter { it.available }
        val quote = ++quoteNumber

        adapter.submitList(items)
        binding.scrollContent.isVisible = items.isNotEmpty()
        binding.bottomBar.isVisible = items.isNotEmpty()
        binding.stateView.root.isVisible = false
        if (items.isEmpty()) {
            binding.stateView.showMessage(
                R.string.cart_empty_title, getString(R.string.cart_empty_message), R.string.browse_menu
            ) { openHome() }
            return
        }

        binding.btnCheckout.isEnabled = available.isNotEmpty()
        showTotals(PriceEstimator.estimate(items))

        if (available.size < items.size) {
            showNote(getString(R.string.cart_remove_unavailable), isError = true)
        } else {
            showNote(getString(R.string.price_checking))
        }
        if (available.isEmpty()) return

        orderRepository.quote(available) { result ->
            if (isDestroyed || quote != quoteNumber) return@quote
            result.onSuccess {
                showTotals(it.totals)
                if (available.size == items.size) showNote(null)
            }.onFailure {
                showNote(getString(R.string.price_not_confirmed, OrderRepository.describe(it)), isError = true)
            }
        }
    }

    private fun showTotals(totals: OrderTotals) {
        binding.priceSummary.show(totals)
        binding.tvTotalPinned.text = Money.format(totals.totalCents)
    }

    private fun showNote(text: String?, isError: Boolean = false) {
        binding.tvPriceNote.isVisible = text != null
        binding.tvPriceNote.text = text
        binding.tvPriceNote.setTextColor(
            ContextCompat.getColor(this, if (isError) R.color.status_error else R.color.text_secondary)
        )
    }
}
