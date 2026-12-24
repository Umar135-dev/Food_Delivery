package com.example.menu_app.bottomsheet

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import com.example.menu_app.R
import com.example.menu_app.model.FoodItem
import com.example.menu_app.utils.Money
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.Chip
import java.util.Locale

class FoodDetailBottomSheet : BottomSheetDialogFragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.dialog_food_detail, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val item = requireArguments().toFoodItem()

        val imgItem = view.findViewById<ImageView>(R.id.detailImageView)
        val tvName = view.findViewById<TextView>(R.id.detailNameTextView)
        val tvPrice = view.findViewById<TextView>(R.id.detailPriceTextView)
        val tvDescription = view.findViewById<TextView>(R.id.detailDescTextView)
        val tvSectionTitle = view.findViewById<TextView>(R.id.detailSectionTitle)
        val primaryChip = view.findViewById<Chip>(R.id.detailPrimaryChip)
        val secondaryChip = view.findViewById<Chip>(R.id.detailSecondaryChip)

        imgItem.setImageResource(item.imageResId)
        tvName.text = item.name
        tvPrice.text = Money.formatRupees(item.price)

        // These IDs match the drink IDs currently used by Drinks.kt.
        val isDrink = item.id.lowercase(Locale.ROOT) in DRINK_ITEM_IDS
        imgItem.scaleType = if (isDrink) {
            ImageView.ScaleType.FIT_CENTER
        } else {
            ImageView.ScaleType.CENTER_CROP
        }

        if (isDrink) {
            primaryChip.text = "Soft Drink"
            secondaryChip.text = "Refreshing"
            tvSectionTitle.text = "About this drink"
        } else {
            primaryChip.text = "🔥 Hot & Fresh"
            secondaryChip.text = "⏱️ 20–30 mins"
            tvSectionTitle.text = "Description"
        }

        // Show the real item description; do not append claims that are not in the item data.
        tvDescription.text = item.description
    }

    companion object {
        private const val ARG_ID = "id"
        private const val ARG_IMAGE = "image"
        private const val ARG_NAME = "name"
        private const val ARG_DESCRIPTION = "description"
        private const val ARG_PRICE = "price"

        /** Android recreates fragments without constructor values, so the item travels in arguments. */
        fun newInstance(item: FoodItem) = FoodDetailBottomSheet().apply {
            arguments = Bundle().apply {
                putString(ARG_ID, item.id)
                putInt(ARG_IMAGE, item.imageResId)
                putString(ARG_NAME, item.name)
                putString(ARG_DESCRIPTION, item.description)
                putDouble(ARG_PRICE, item.price)
            }
        }

        /** Restores only the values this sheet displays. */
        private fun Bundle.toFoodItem() = FoodItem(
            id = getString(ARG_ID).orEmpty(),
            imageResId = getInt(ARG_IMAGE),
            name = getString(ARG_NAME).orEmpty(),
            description = getString(ARG_DESCRIPTION).orEmpty(),
            price = getDouble(ARG_PRICE)
        )

        private val DRINK_ITEM_IDS = setOf(
            "coca_cola",
            "mirinda",
            "pepsi"
        )
    }
}