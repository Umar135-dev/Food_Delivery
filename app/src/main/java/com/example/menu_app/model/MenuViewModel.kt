package com.example.menu_app.model

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import java.util.Locale


class MenuViewModel : ViewModel() {

    private var currentSearchQuery = ""
    private var currentSelectedCategory = "All"

    private val _filteredFoodList = MutableLiveData<List<FoodItem>>()
    val filteredFoodList: LiveData<List<FoodItem>> get() = _filteredFoodList

    init {
        filterMenuData()
    }

    fun setSearchQuery(query: String) {
        currentSearchQuery = query.trim().lowercase(Locale.ROOT)
        filterMenuData()
    }

    fun setCategory(category: String) {
        currentSelectedCategory = category.trim()
        filterMenuData()
    }

    private fun filterMenuData() {
        val selectedCategory = currentSelectedCategory.lowercase(Locale.ROOT)
        val query = currentSearchQuery

        val filtered = foodList.filter { item ->
            val matchesCategory = when (selectedCategory) {
                "all", "" -> true
                "burgers" -> item.name.contains("Burger", ignoreCase = true)
                "sandwiches" -> item.name.contains("Sandwich", ignoreCase = true)
                "fries" -> item.name.contains("Fries", ignoreCase = true)
                "pizza" -> item.name.contains("Pizza", ignoreCase = true)
                "drinks" -> item.category.equals("Drinks", ignoreCase = true)
                "food" -> !item.category.equals("Drinks", ignoreCase = true)
                else -> item.category.equals(currentSelectedCategory, ignoreCase = true)
            }

            val matchesSearch = query.isBlank() ||
                    item.name.lowercase(Locale.ROOT).contains(query) ||
                    item.description.lowercase(Locale.ROOT).contains(query)

            matchesCategory && matchesSearch
        }

        _filteredFoodList.value = filtered
    }
}
