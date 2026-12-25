package com.example.menu_app

import com.example.menu_app.admin.AdminItemForm
import com.example.menu_app.admin.AdminItemForm.Field
import com.example.menu_app.admin.MenuFilter
import com.example.menu_app.data.MenuItem
import com.example.menu_app.data.OrderStatus
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminMenuTest {

    private val item = MenuItem(
        id = "zinger", name = "Zinger", subtitle = "", description = "Crispy", price = 450.0,
        rating = 0.0, imageUrl = "", available = true, maxQuantity = 10, category = "Burgers"
    )

    private val form = AdminItemForm(
        name = "Zinger", subtitle = "", description = "Crispy", price = "450",
        category = "Burgers", imageUrl = "", maxQuantity = "10", available = true
    )

    @Test
    fun requiredFieldsAreChecked() {
        val empty = AdminItemForm("  ", "", "", "", "", "", "", false)
        assertEquals(setOf(Field.NAME, Field.PRICE, Field.CATEGORY), empty.errors(null).keys)
        assertTrue(form.errors(null).isEmpty())
        assertTrue(form.errors(item).isEmpty())
    }

    @Test
    fun wrongValuesAreRefused() {
        for (price in listOf("0", "-5", "abc", "10.999", "1000001", ".")) {
            assertEquals(price, setOf(Field.PRICE), form.copy(price = price).errors(null).keys)
        }
        for (price in listOf("1,250", "0.5", "650.50", "1000000")) {
            assertTrue(price, form.copy(price = price).errors(null).isEmpty())
        }
        for (url in listOf("http://a.com/x.jpg", "https://", "file:///x", "https://u:p@a.com/x")) {
            assertEquals(url, setOf(Field.IMAGE_URL), form.copy(imageUrl = url).errors(null).keys)
        }
        assertTrue(form.copy(imageUrl = "https://a.com/x.jpg?t=1").errors(null).isEmpty())
        assertEquals(setOf(Field.MAX_QUANTITY), form.copy(maxQuantity = "0").errors(null).keys)
        assertEquals(setOf(Field.MAX_QUANTITY), form.copy(maxQuantity = "").errors(item).keys)
    }

    @Test
    fun onlyRealChangesAreSent() {
        assertTrue(form.changes(item).isEmpty())
        assertTrue(form.copy(price = "450.00").changes(item).isEmpty())
        assertEquals(
            mapOf("price" to BigDecimal("499.5"), "available" to false),
            form.copy(price = "499.5", available = false).changes(item)
        )
        assertEquals(mapOf("description" to ""), form.copy(description = " ").changes(item))
    }

    @Test
    fun newItemsSendEveryFilledField() {
        assertEquals(
            setOf("name", "description", "category", "price", "maxQuantity", "available"),
            form.changes(null).keys
        )
    }

    @Test
    fun pricesAreShownWithoutExtraZeros() {
        assertEquals("450", AdminItemForm.priceText(450.0))
        assertEquals("650.5", AdminItemForm.priceText(650.5))
        assertEquals("", AdminItemForm.priceText(0.0))
    }

    @Test
    fun archivedItemsAppearOnlyInTheirOwnFilter() {
        val archived = item.copy(available = false, archived = true)
        assertEquals(listOf(MenuFilter.ARCHIVED), MenuFilter.entries.filter { it.accepts(archived) })
        assertEquals(
            listOf(MenuFilter.ALL, MenuFilter.AVAILABLE), MenuFilter.entries.filter { it.accepts(item) }
        )
    }

    @Test
    fun orderStatusesAreReadable() {
        assertEquals("Out for delivery", OrderStatus.label("out_for_delivery"))
        assertEquals("Placed", OrderStatus.label("placed"))
    }
}
