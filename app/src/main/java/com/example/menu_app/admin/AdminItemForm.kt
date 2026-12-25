package com.example.menu_app.admin

import com.example.menu_app.R
import com.example.menu_app.data.MenuItem
import com.example.menu_app.utils.Money
import java.math.BigDecimal

/**
 * Checks the item form and works out what to send. The server checks everything again;
 * this only gives faster and clearer messages. No Android code, so it is unit tested.
 */
data class AdminItemForm(
    val name: String,
    val subtitle: String,
    val description: String,
    val price: String,
    val category: String,
    val imageUrl: String,
    val maxQuantity: String,
    val available: Boolean
) {
    enum class Field { NAME, PRICE, CATEGORY, IMAGE_URL, MAX_QUANTITY }

    private val amount: BigDecimal? = price.trim().replace(",", "").toBigDecimalOrNull()
    private val quantity: Int? = maxQuantity.trim().toIntOrNull()

    /** Message resource for each wrong field. [original] is null for a new item. */
    fun errors(original: MenuItem?): Map<Field, Int> = buildMap {
        if (name.none { it.isLetterOrDigit() }) put(Field.NAME, R.string.admin_error_name)

        if (amount == null || amount <= BigDecimal.ZERO || amount > MAX_PRICE) {
            put(Field.PRICE, R.string.admin_error_price)
        } else if (amount.stripTrailingZeros().scale() > 2) {
            put(Field.PRICE, R.string.admin_error_price_decimals)
        }

        if (category.isBlank()) put(Field.CATEGORY, R.string.admin_error_category)

        val url = imageUrl.trim()
        if (url.isNotEmpty() && url != original?.imageUrl && !HTTPS_URL.matches(url)) {
            put(Field.IMAGE_URL, R.string.admin_error_image_url)
        }

        val leftEmpty = original == null && maxQuantity.isBlank()
        if (!leftEmpty && (quantity == null || quantity !in 1..999)) {
            put(Field.MAX_QUANTITY, R.string.admin_error_quantity)
        }
    }

    /** Fields to send: everything for a new item, only real changes for an existing one. */
    fun changes(original: MenuItem?): Map<String, Any> = buildMap {
        fun add(field: String, value: String, old: String?) {
            if (if (old == null) value.isNotEmpty() else value != old) put(field, value)
        }

        add("name", name.trim(), original?.name)
        add("subtitle", subtitle.trim(), original?.subtitle)
        add("description", description.trim(), original?.description)
        add("category", category, original?.category)
        add("imageUrl", imageUrl.trim(), original?.imageUrl)

        if (amount != null && Money.toCents(amount.toDouble()) != original?.let { Money.toCents(it.price) }) {
            put("price", amount)
        }
        if (quantity != null && quantity != original?.maxQuantity) put("maxQuantity", quantity)
        if (available != original?.available) put("available", available)
    }

    companion object {
        private val MAX_PRICE = BigDecimal(1_000_000)
        private val HTTPS_URL = Regex("https://[^\\s/@]+\\.[^\\s/@]+(/\\S*)?", RegexOption.IGNORE_CASE)

        /** 450.0 -> "450", 650.5 -> "650.5" */
        fun priceText(price: Double): String =
            if (price <= 0.0) "" else BigDecimal.valueOf(price).stripTrailingZeros().toPlainString()
    }
}
