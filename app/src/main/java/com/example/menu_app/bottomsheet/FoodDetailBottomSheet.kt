package com.example.menu_app.bottomsheet

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import com.example.menu_app.R
import com.example.menu_app.data.MenuCategories
import com.example.menu_app.data.MenuItem
import com.example.menu_app.utils.Money
import com.example.menu_app.utils.loadMenuImage
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.Chip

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

        val item = requireArguments()

        val imgItem = view.findViewById<ImageView>(R.id.detailImageView)
        val tvName = view.findViewById<TextView>(R.id.detailNameTextView)
        val tvPrice = view.findViewById<TextView>(R.id.detailPriceTextView)
        val tvDescription = view.findViewById<TextView>(R.id.detailDescTextView)
        val tvSectionTitle = view.findViewById<TextView>(R.id.detailSectionTitle)
        val primaryChip = view.findViewById<Chip>(R.id.detailPrimaryChip)
        val secondaryChip = view.findViewById<Chip>(R.id.detailSecondaryChip)

        imgItem.loadMenuImage(
            item.getString(ARG_ID).orEmpty(),
            item.getString(ARG_IMAGE_URL).orEmpty()
        )
        tvName.text = item.getString(ARG_NAME)
        tvPrice.text = Money.formatRupees(item.getDouble(ARG_PRICE))

        val isDrink = item.getString(ARG_CATEGORY) == MenuCategories.DRINKS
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
        tvDescription.text = item.getString(ARG_DESCRIPTION)
    }

    companion object {
        private const val ARG_ID = "id"
        private const val ARG_IMAGE_URL = "image_url"
        private const val ARG_NAME = "name"
        private const val ARG_DESCRIPTION = "description"
        private const val ARG_PRICE = "price"
        private const val ARG_CATEGORY = "category"

        /** Android recreates fragments without constructor values, so the item travels in arguments. */
        fun newInstance(item: MenuItem) = FoodDetailBottomSheet().apply {
            arguments = Bundle().apply {
                putString(ARG_ID, item.id)
                putString(ARG_IMAGE_URL, item.imageUrl)
                putString(ARG_NAME, item.name)
                putString(ARG_DESCRIPTION, item.description)
                putDouble(ARG_PRICE, item.price)
                putString(ARG_CATEGORY, item.category)
            }
        }
    }
}
