package com.example.menu_app.model

import com.example.menu_app.R

data class FoodItem(
    val id: String,              // Must match the Firestore document ID in "menu".
    val imageResId: Int,
    val name: String,
    val description: String,
    val price: Double,           // Whole PKR from Firestore; decimal values may represent paisa.
    val category: String = "Food",
    val available: Boolean = true,
    val maxQuantity: Int = 10
)


val foodList = listOf(
    FoodItem(
        id = "crispy_beef_burger",
        imageResId = R.drawable.crispy_beef_burger,
        name = "Crispy Beef Burger",
        description = "Crispy beef burger with cheese",
        price = 450.0
    ),
    FoodItem(
        id = "chicken_sandwich",
        imageResId = R.drawable.club_sandwich,
        name = "Chicken Sandwich",
        description = "Grilled chicken sandwich",
        price = 300.0
    ),
    FoodItem(
        id = "peri_peri_fries",
        imageResId = R.drawable.peri_peri_fries,
        name = "Peri Peri Fries",
        description = "Spicy peri peri seasoned fries",
        price = 500.0
    ),
    FoodItem(
        id = "coca_cola",
        imageResId = R.drawable.coca_cola,
        name = "Coca-Cola",
        description = "Classic taste, always refreshing.",
        price = 150.0,
        category = "Drinks"
    ),
    FoodItem(
        id = "mirinda",
        imageResId = R.drawable.mirinda,
        name = "Mirinda",
        description = "Bright, bold orange refreshment.",
        price = 150.0,
        category = "Drinks"
    ),
    FoodItem(
        id = "pepsi",
        imageResId = R.drawable.pepsi,
        name = "Pepsi",
        description = "Bold taste. Endless refreshment.",
        price = 150.0,
        category = "Drinks"
    )
)