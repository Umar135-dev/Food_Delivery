package com.example.menu_app.activities

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.example.menu_app.R
import com.example.menu_app.data.CartManager
import com.example.menu_app.data.MenuCategories
import com.example.menu_app.data.MenuItem
import com.example.menu_app.databinding.ActivityFoodDetailBinding
import com.example.menu_app.repository.MenuRepository
import com.example.menu_app.repository.OrderRepository
import com.example.menu_app.utils.Money
import com.example.menu_app.utils.applySystemBarInsets
import com.example.menu_app.utils.enableBrandEdgeToEdge
import com.example.menu_app.utils.loadMenuImage
import com.example.menu_app.utils.showLoading
import com.example.menu_app.utils.showMessage
import java.util.Locale

/** One food or drink item, read from the live menu when the screen opens. */
class FoodDetailActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_MENU_ITEM_ID = "menu_item_id"
        private const val STATE_QUANTITY = "quantity"

        fun start(context: Context, menuItemId: String) {
            context.startActivity(
                Intent(context, FoodDetailActivity::class.java).putExtra(EXTRA_MENU_ITEM_ID, menuItemId),
            )
        }
    }

    private lateinit var binding: ActivityFoodDetailBinding
    private val menuRepository = MenuRepository()
    private var item: MenuItem? = null
    private var quantity = 1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableBrandEdgeToEdge()
        binding = ActivityFoodDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(bottomId = R.id.bottomBar, hideBottomWhenCramped = true)
        CartManager.init(applicationContext)
        quantity = savedInstanceState?.getInt(STATE_QUANTITY) ?: 1

        binding.btnBack.setOnClickListener { finish() }

        val menuItemId = intent.getStringExtra(EXTRA_MENU_ITEM_ID)
        if (menuItemId.isNullOrBlank()) {
            finish()
            return
        }

        binding.btnMinus.setOnClickListener {
            quantity--
            showQuantity()
        }
        binding.btnPlus.setOnClickListener {
            quantity++
            showQuantity()
        }
        binding.btnAddToCart.setOnClickListener {
            val menuItem = item ?: return@setOnClickListener
            val message = if (addToCart(menuItem)) getString(R.string.detail_added)
            else getString(R.string.max_per_order, menuItem.maxQuantity)
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            showQuantity()
        }
        binding.btnBuyNow.setOnClickListener {
            addToCart(item ?: return@setOnClickListener)
            startActivity(Intent(this, CartActivity::class.java))
        }

        loadItem(menuItemId)
    }

    override fun onResume() {
        super.onResume()
        // The cart can have changed while it was open on top of this screen.
        if (item != null) showQuantity()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_QUANTITY, quantity)
    }

    private fun loadItem(id: String) {
        binding.stateView.showLoading()
        menuRepository.getItem(id) { result ->
            if (isDestroyed) return@getItem
            result.onSuccess { bind(it) }.onFailure {
                binding.stateView.showMessage(
                    R.string.detail_error_title, OrderRepository.describe(it), R.string.menu_retry
                ) { loadItem(id) }
            }
        }
    }

    private fun bind(menuItem: MenuItem) {
        item = menuItem
        binding.stateView.root.isVisible = false
        binding.scrollContent.visibility = View.VISIBLE
        binding.bottomBar.isVisible = menuItem.available
        binding.orderOptions.isVisible = menuItem.available

        // A whole bottle is easier to recognise than its middle.
        binding.imgFood.scaleType =
            if (menuItem.category == MenuCategories.DRINKS) ImageView.ScaleType.FIT_CENTER
            else ImageView.ScaleType.CENTER_CROP
        binding.imgFood.loadMenuImage(menuItem.id, menuItem.imageUrl)

        binding.tvFoodName.text = menuItem.name
        binding.tvFoodSubtitle.text = menuItem.subtitle
        binding.tvFoodSubtitle.isVisible = menuItem.subtitle.isNotBlank()
        binding.tvPrice.text = Money.formatRupees(menuItem.price)
        binding.tvDescription.text =
            menuItem.description.ifBlank { getString(R.string.detail_no_description) }
        binding.tvRating.isVisible = menuItem.rating > 0
        binding.tvRating.text =
            getString(R.string.detail_rating, String.format(Locale.US, "%.1f", menuItem.rating))

        val available = menuItem.available
        binding.tvAvailability.setText(
            if (available) R.string.detail_available else R.string.menu_unavailable
        )
        binding.tvAvailability.setTextColor(
            ContextCompat.getColor(this, if (available) R.color.status_success else R.color.status_error)
        )
        binding.tvAvailability.backgroundTintList = ColorStateList.valueOf(
            ContextCompat.getColor(this, if (available) R.color.surface_success else R.color.surface_error)
        )
        showQuantity()
    }

    private fun showQuantity() {
        val menuItem = item ?: return
        val max = menuItem.maxQuantity.coerceAtLeast(1)
        val inCart = CartManager.quantityOf(menuItem.id)

        quantity = quantity.coerceIn(1, max)
        binding.tvQuantity.text = quantity.toString()
        binding.btnMinus.isEnabled = quantity > 1
        binding.btnPlus.isEnabled = quantity < max
        binding.btnMinus.alpha = if (binding.btnMinus.isEnabled) 1f else 0.4f
        binding.btnPlus.alpha = if (binding.btnPlus.isEnabled) 1f else 0.4f
        binding.tvInCart.isVisible = inCart > 0
        binding.tvInCart.text = getString(R.string.detail_in_cart, inCart)
        binding.tvTotal.text = Money.format(Money.toCents(menuItem.price) * quantity)
    }

    /** Returns false when the cart could not take the whole quantity. */
    private fun addToCart(menuItem: MenuItem): Boolean {
        val before = CartManager.quantityOf(menuItem.id)
        val note = binding.etSpecialInstructions.text?.toString()?.trim().orEmpty()
        return CartManager.add(menuItem, quantity, note) == before + quantity
    }
}
