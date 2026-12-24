package com.example.menu_app

import com.example.menu_app.data.CartItem
import com.example.menu_app.data.OrderTotals
import com.example.menu_app.utils.PriceEstimator
import com.example.menu_app.utils.PricingRules
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class PriceEstimatorTest {

    private fun cart(price: Double) = listOf(
        CartItem(
            menuItemId = "a", name = "A", subtitle = "", imageUrl = "",
            unitPrice = price, quantity = 1, maxQuantity = 10
        )
    )

    @After
    fun restoreDefaults() {
        PriceEstimator.rules = PricingRules()
    }

    @Test
    fun defaultsAreUnchanged() {
        assertEquals(OrderTotals(2000, 299, 100, 2399), PriceEstimator.estimate(cart(20.0)))
        assertEquals(OrderTotals(3000, 0, 150, 3150), PriceEstimator.estimate(cart(30.0)))
    }

    @Test
    fun serverSettingsAreFollowed() {
        PriceEstimator.rules = PricingRules(15000, 200000, 7.5)

        assertEquals(OrderTotals(100000, 15000, 7500, 122500), PriceEstimator.estimate(cart(1000.0)))
        assertEquals(OrderTotals(200000, 0, 15000, 215000), PriceEstimator.estimate(cart(2000.0)))
    }
}
