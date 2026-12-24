package com.example.menu_app.utils

import android.widget.ImageView
import com.bumptech.glide.Glide
import com.example.menu_app.R

/** Images shipped with the app, used when a menu document has no working imageUrl. */
private val BUNDLED_MENU_IMAGES = mapOf(
    "crispy_beef_burger" to R.drawable.crispy_beef_burger,
    "chicken_sandwich" to R.drawable.club_sandwich,
    "peri_peri_fries" to R.drawable.peri_peri_fries,
    "coca_cola" to R.drawable.coca_cola,
    "mirinda" to R.drawable.mirinda,
    "pepsi" to R.drawable.pepsi
)

/** Shows the Firestore image, then the bundled image, then a generic placeholder. */
fun ImageView.loadMenuImage(menuItemId: String, imageUrl: String) {
    val fallback = BUNDLED_MENU_IMAGES[menuItemId] ?: R.drawable.ic_food_placeholder
    val request = Glide.with(this)
    val image = if (imageUrl.isNotBlank()) request.load(imageUrl) else request.load(fallback)

    image.placeholder(R.drawable.ic_food_placeholder)
        .error(fallback)
        .into(this)
}
