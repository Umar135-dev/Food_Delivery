package com.example.menu_app.data

import java.util.Locale

/** Category names and filtering rules for the menu. Pure Kotlin, so it is unit tested. */
object MenuCategories {
    const val ALL = "All"
    const val DRINKS = "Drinks"
    const val FOOD = "Food"

    private val DRINK_IDS = setOf("coca_cola", "mirinda", "pepsi")

    private val ALIASES = mapOf(
        "drink" to DRINKS,
        "beverage" to DRINKS,
        "beverages" to DRINKS,
        "burger" to "Burgers",
        "sandwich" to "Sandwiches"
    )

    /** Used only when a menu document has no specific category. */
    private val NAME_HINTS = listOf(
        "burger" to "Burgers",
        "sandwich" to "Sandwiches",
        "fries" to "Fries",
        "pizza" to "Pizza"
    )

    private val DISPLAY_ORDER = listOf("Burgers", "Sandwiches", "Fries")

    fun resolve(id: String, name: String, rawCategory: String): String {
        val raw = rawCategory.trim().lowercase(Locale.ROOT)
        return when {
            id.lowercase(Locale.ROOT) in DRINK_IDS -> DRINKS
            raw.isEmpty() || raw == "food" ->
                NAME_HINTS.firstOrNull { (hint, _) -> name.contains(hint, ignoreCase = true) }
                    ?.second ?: FOOD
            else -> ALIASES[raw] ?: raw.split(Regex("\\s+"))
                .joinToString(" ") { word -> word.replaceFirstChar { it.titlecase(Locale.ROOT) } }
        }
    }

    /** Categories present in [items], in the order their chips are shown. */
    fun listFrom(items: List<MenuItem>): List<String> =
        items.map { it.category }.distinct().sortedWith(compareBy(::rank, { it }))

    fun sort(items: List<MenuItem>): List<MenuItem> =
        items.sortedWith(compareBy({ rank(it.category) }, { it.category }, { it.name }))

    fun filter(items: List<MenuItem>, category: String, query: String): List<MenuItem> {
        val text = query.trim()
        return items.filter { item ->
            (category == ALL || item.category == category) &&
                    (text.isEmpty() ||
                            item.name.contains(text, ignoreCase = true) ||
                            item.description.contains(text, ignoreCase = true))
        }
    }

    private fun rank(category: String): Int = when (category) {
        DRINKS -> Int.MAX_VALUE
        in DISPLAY_ORDER -> DISPLAY_ORDER.indexOf(category)
        else -> DISPLAY_ORDER.size
    }
}
