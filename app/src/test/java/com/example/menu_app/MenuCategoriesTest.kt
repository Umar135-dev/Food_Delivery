package com.example.menu_app

import com.example.menu_app.data.MenuCategories
import com.example.menu_app.data.MenuItem
import org.junit.Assert.assertEquals
import org.junit.Test

class MenuCategoriesTest {

    private fun item(id: String, name: String, category: String, description: String = "") = MenuItem(
        id = id, name = name, subtitle = "", description = description, price = 100.0, rating = 0.0,
        imageUrl = "", available = true, maxQuantity = 10,
        category = MenuCategories.resolve(id, name, category)
    )

    private val burger = item("crispy_beef_burger", "Crispy Beef Burger", "Food", "With cheese")
    private val sandwich = item("chicken_sandwich", "Chicken Sandwich", "")
    private val fries = item("peri_peri_fries", "Peri Peri Fries", "food")
    private val cola = item("coca_cola", "Coca-Cola", "Food")
    private val biryani = item("biryani", "Chicken Biryani", "rice dishes")
    private val menu = listOf(cola, biryani, fries, sandwich, burger)

    @Test
    fun genericCategoriesFallBackToTheItemName() {
        assertEquals("Burgers", burger.category)
        assertEquals("Sandwiches", sandwich.category)
        assertEquals("Fries", fries.category)
        assertEquals("Food", MenuCategories.resolve("soup", "Hot Soup", ""))
    }

    @Test
    fun firestoreCategoryWinsOverTheItemName() {
        assertEquals("Deals", MenuCategories.resolve("d1", "Burger and Fries", "deals"))
        assertEquals("Rice Dishes", biryani.category)
    }

    @Test
    fun drinkSpellingsBecomeOneCategory() {
        assertEquals("Drinks", cola.category)
        listOf("drink", "Drinks", " BEVERAGE ", "beverages").forEach {
            assertEquals("Drinks", MenuCategories.resolve("lemonade", "Lemonade", it))
        }
    }

    @Test
    fun chipsKeepTheFamiliarOrderWithDrinksLast() {
        assertEquals(
            listOf("Burgers", "Sandwiches", "Fries", "Rice Dishes", "Drinks"),
            MenuCategories.listFrom(menu)
        )
        assertEquals(
            listOf(burger, sandwich, fries, biryani, cola),
            MenuCategories.sort(menu)
        )
    }

    @Test
    fun filterCombinesCategoryAndSearch() {
        assertEquals(menu, MenuCategories.filter(menu, MenuCategories.ALL, "  "))
        assertEquals(listOf(biryani, sandwich), MenuCategories.filter(menu, MenuCategories.ALL, "chicken"))
        assertEquals(listOf(sandwich), MenuCategories.filter(menu, "Sandwiches", "CHICKEN"))
        assertEquals(listOf(burger), MenuCategories.filter(menu, MenuCategories.ALL, "cheese"))
        assertEquals(emptyList<MenuItem>(), MenuCategories.filter(menu, "Drinks", "burger"))
    }
}
