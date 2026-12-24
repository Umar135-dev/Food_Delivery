package com.example.menu_app.utils

import com.example.menu_app.data.CartItem
import com.example.menu_app.data.OrderTotals
import java.text.NumberFormat
import java.util.Locale


object Money {
    const val CURRENCY_SYMBOL = "Rs. "

    /** Convert a whole-rupee or fractional-rupee Firestore price to paisa. */
    fun toCents(price: Double): Long = Math.round(price * 100.0)


    fun format(cents: Long): String {
        val hasPaisa = cents % 100L != 0L
        val formatter = NumberFormat.getNumberInstance(Locale.US).apply {
            isGroupingUsed = true
            minimumFractionDigits = if (hasPaisa) 2 else 0
            maximumFractionDigits = if (hasPaisa) 2 else 0
        }
        return CURRENCY_SYMBOL + formatter.format(cents / 100.0)
    }

    /** Format a rupee value (not paisa) such as a Firestore menu `price`. */
    fun formatRupees(price: Double): String = format(toCents(price))

    /**
     * Format legacy UI-model values such as `450 Rs` or `Rs. 450` using the
     * same PKR formatter used by cart, checkout, and order screens.
     */
    fun formatRupees(priceText: String): String {
        val numericPrice = priceText
            .trim()
            .replace(",", "")
            .replace(Regex("[^0-9.\\-]"), "")
            .toDoubleOrNull()
            ?: return priceText

        return formatRupees(numericPrice)
    }
}

object PriceEstimator {
    private const val DELIVERY_FEE_PAISA = 299L
    private const val FREE_DELIVERY_OVER_PAISA = 3000L
    private const val TAX_PERCENT = 5L

    fun estimate(items: List<CartItem>): OrderTotals {
        val subtotal = items.filter { it.available }.sumOf { it.lineTotalCents }
        val delivery =
            if (subtotal == 0L || subtotal >= FREE_DELIVERY_OVER_PAISA) 0L else DELIVERY_FEE_PAISA
        val tax = Math.round(subtotal * TAX_PERCENT / 100.0)
        return OrderTotals(subtotal, delivery, tax, subtotal + delivery + tax)
    }
}

object Validators {
    fun isValidPhone(value: String): Boolean = value.count { it.isDigit() } in 10..15
    fun isValidPincode(value: String): Boolean =
        value.length in 4..10 && value.all { it.isLetterOrDigit() }
}