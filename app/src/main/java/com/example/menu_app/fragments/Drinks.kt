package com.example.menu_app.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.example.menu_app.R
import com.example.menu_app.activities.MainActivity
import com.example.menu_app.data.CartManager
import com.example.menu_app.data.MenuItem
import com.example.menu_app.model.foodList
import com.example.menu_app.repository.MenuRepository
import com.example.menu_app.utils.Money
import com.google.firebase.firestore.ListenerRegistration

class Drinks : Fragment() {

    private data class DrinkSpec(
        val id: String,
        val priceViewId: Int,
        val addButtonId: Int,
        val counterId: Int,
        val minusButtonId: Int,
        val quantityId: Int,
        val plusButtonId: Int
    )

    private data class DrinkRow(
        val item: MenuItem,
        val price: TextView,
        val addButton: Button,
        val counter: LinearLayout,
        val quantity: TextView,
        val minusButton: Button,
        val plusButton: Button
    )

    private val menuRepository = MenuRepository()

    private val drinkSpecs = listOf(
        DrinkSpec(
            "coca_cola",
            R.id.tvColaPrice,
            R.id.btnAddCola,
            R.id.layoutColaCounter,
            R.id.btnColaMinus,
            R.id.tvColaQty,
            R.id.btnColaPlus
        ),
        DrinkSpec(
            "mirinda",
            R.id.tvMirindaPrice,
            R.id.btnAddMirinda,
            R.id.layoutMirindaCounter,
            R.id.btnMirindaMinus,
            R.id.tvMirindaQty,
            R.id.btnMirindaPlus
        ),
        DrinkSpec(
            "pepsi",
            R.id.tvPepsiPrice,
            R.id.btnAddPepsi,
            R.id.layoutPepsiCounter,
            R.id.btnPepsiMinus,
            R.id.tvPepsiQty,
            R.id.btnPepsiPlus
        )
    )

    private val rows = mutableListOf<DrinkRow>()
    private var contentView: View? = null
    private var menuListener: ListenerRegistration? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_drinks, container, false).also {
        contentView = it
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        CartManager.init(requireContext().applicationContext)
        loadDrinkItems(view)
    }

    override fun onResume() {
        super.onResume()
        refreshCounters()
    }

    override fun onDestroyView() {
        contentView = null
        menuListener?.remove()
        menuListener = null
        rows.clear()
        super.onDestroyView()
    }

    private fun loadDrinkItems(root: View) {
        val drinkIds = drinkSpecs.map { it.id }.toSet()

        menuListener?.remove()
        menuListener = menuRepository.listenMenu { result ->
            if (!isAdded || contentView !== root) return@listenMenu

            val currentMenu = result.getOrElse { error ->
                Toast.makeText(
                    requireContext(),
                    "Could not load current drink prices: ${error.localizedMessage.orEmpty()}",
                    Toast.LENGTH_LONG
                ).show()
                emptyList()
            }.filter { it.id in drinkIds }.associateBy { it.id }

            rows.clear()
            drinkSpecs.forEach { spec ->
                val liveItem = currentMenu[spec.id]
                val fallback = foodList.firstOrNull { it.id == spec.id }

                // FoodItem.price may be a String or a numeric type in the current model.
                // Convert it to text before parsing so both types are supported.
                val fallbackPrice = fallback?.price
                    ?.toString()
                    ?.replace(Regex("[^0-9.]"), "")
                    ?.toDoubleOrNull()
                    ?: 0.0

                val item = liveItem ?: MenuItem(
                    id = spec.id,
                    name = fallback?.name.orEmpty(),
                    subtitle = "",
                    description = fallback?.description.orEmpty(),
                    price = fallbackPrice,
                    rating = 0.0,
                    imageUrl = "",
                    available = false,
                    maxQuantity = MAX_PER_ORDER,
//                    category = "Drinks"
                )

                bindDrink(root, spec, item, foundInFirestore = liveItem != null)
            }

            refreshCounters()
        }
    }

    private fun bindDrink(
        root: View,
        spec: DrinkSpec,
        item: MenuItem,
        foundInFirestore: Boolean
    ) {
        val row = DrinkRow(
            item = item,
            price = root.findViewById(spec.priceViewId),
            addButton = root.findViewById(spec.addButtonId),
            counter = root.findViewById(spec.counterId),
            quantity = root.findViewById(spec.quantityId),
            minusButton = root.findViewById(spec.minusButtonId),
            plusButton = root.findViewById(spec.plusButtonId)
        )
        rows.add(row)

        row.price.text = Money.formatRupees(item.price)

        val canOrder = foundInFirestore && item.available
        row.addButton.isEnabled = canOrder
        row.addButton.text = if (canOrder) "Add to cart" else "Unavailable"
        row.addButton.alpha = if (canOrder) 1f else 0.55f

        row.addButton.setOnClickListener {
            if (!canOrder) return@setOnClickListener
            CartManager.add(item, 1, "")
            onCartChanged()
        }

        row.plusButton.setOnClickListener {
            if (!canOrder) return@setOnClickListener

            val current = quantityInCart(item.id)
            if (current >= item.maxQuantity) {
                Toast.makeText(
                    requireContext(),
                    "Maximum ${item.maxQuantity} per order",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                CartManager.setQuantity(item.id, current + 1)
                onCartChanged()
            }
        }

        row.minusButton.setOnClickListener {
            val current = quantityInCart(item.id)
            if (current > 1) {
                CartManager.setQuantity(item.id, current - 1)
            } else if (current == 1) {
                CartManager.remove(item.id)
            }
            onCartChanged()
        }
    }

    private fun onCartChanged() {
        refreshCounters()
        (activity as? MainActivity)?.updateCartBadge()
    }

    private fun refreshCounters() {
        rows.forEach { row ->
            val quantity = quantityInCart(row.item.id)
            row.addButton.visibility = if (quantity > 0) View.GONE else View.VISIBLE
            row.counter.visibility = if (quantity > 0) View.VISIBLE else View.GONE
            row.quantity.text = quantity.toString()
            row.minusButton.isEnabled = quantity > 0
            row.plusButton.isEnabled =
                row.item.available && quantity in 1 until row.item.maxQuantity
        }
    }

    private fun quantityInCart(id: String): Int =
        CartManager.getItems().firstOrNull { it.menuItemId == id }?.quantity ?: 0

    private companion object {
        const val MAX_PER_ORDER = 10
    }
}