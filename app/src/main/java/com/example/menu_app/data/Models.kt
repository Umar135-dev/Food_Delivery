package com.example.menu_app.data

import com.example.menu_app.utils.Money
import com.google.firebase.firestore.FieldValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


data class MenuItem(
    val id: String,
    val name: String,
    val subtitle: String,
    val description: String,
    val price: Double,
    val rating: Double,
    val imageUrl: String,
    val available: Boolean,
    val maxQuantity: Int,
    val category: String = MenuCategories.FOOD,
    /** Taken off the menu by an administrator. Customers never see these. */
    val archived: Boolean = false
)


data class CartItem(
    val menuItemId: String,
    val name: String,
    val subtitle: String,
    val imageUrl: String,
    val unitPrice: Double,
    val quantity: Int,
    val maxQuantity: Int,
    val available: Boolean = true,
    val note: String = ""
) {
    val lineTotalCents: Long get() = Money.toCents(unitPrice) * quantity
}


data class Address(
    val id: String = "",
    val label: String = "Home",
    val fullName: String,
    val phone: String,
    val pincode: String = "",
    val state: String = "",
    val city: String = "",
    val house: String = "",
    val roadArea: String = "",
    val formattedAddress: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null
) {

    fun toRequestMap(): Map<String, Any> {
        val result = mutableMapOf<String, Any>(
            "label" to label,
            "fullName" to fullName,
            "phone" to phone,
            "pincode" to pincode,
            "state" to state,
            "city" to city,
            "house" to house,
            "roadArea" to roadArea,
            "formattedAddress" to formattedAddress
        )

        latitude?.let { result["latitude"] = it }
        longitude?.let { result["longitude"] = it }

        return result
    }

    fun toFirestoreMap(): Map<String, Any> =
        toRequestMap() + ("updatedAt" to FieldValue.serverTimestamp())

    fun summary(): String {
        if (formattedAddress.isNotBlank()) return formattedAddress

        return listOf(house, roadArea, city, state, pincode)
            .filter { it.isNotBlank() }
            .joinToString(", ")
    }

    companion object {
        fun fromMap(map: Map<*, *>, id: String = ""): Address {
            fun firstText(vararg keys: String): String =
                keys.firstNotNullOfOrNull { key ->
                    (map[key] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                }.orEmpty()

            val roadArea = firstText("roadArea", "street", "area")
            val formattedAddress = firstText(
                "formattedAddress",
                "addressLine",
                "fullAddress",
                "address",
                "roadArea",
                "street",
                "area"
            )

            return Address(
                id = id,
                label = firstText("label").ifBlank { "Home" },
                fullName = firstText("fullName", "name"),
                phone = firstText("phone", "phoneNumber"),
                pincode = firstText("pincode", "postalCode"),
                state = firstText("state", "adminArea"),
                city = firstText("city", "locality"),
                house = firstText("house", "houseNumber", "apartment"),
                roadArea = roadArea,
                formattedAddress = formattedAddress,
                latitude = (map["latitude"] as? Number)?.toDouble(),
                longitude = (map["longitude"] as? Number)?.toDouble()
            )
        }
    }
}

data class OrderTotals(
    val subtotalCents: Long,
    val deliveryCents: Long,
    val taxCents: Long,
    val totalCents: Long
)

data class OrderLine(
    val menuItemId: String,
    val name: String,
    val quantity: Int,
    val unitPriceCents: Long,
    val lineTotalCents: Long,
    val note: String
) {
    constructor(item: CartItem) : this(
        menuItemId = item.menuItemId,
        name = item.name,
        quantity = item.quantity,
        unitPriceCents = Money.toCents(item.unitPrice),
        lineTotalCents = item.lineTotalCents,
        note = item.note
    )

    companion object {
        /** Reads one line of the snapshot saved with an order. */
        fun fromMap(map: Map<*, *>) = OrderLine(
            menuItemId = map["menuItemId"] as? String ?: "",
            name = map["name"] as? String ?: "",
            quantity = (map["quantity"] as? Number)?.toInt() ?: 0,
            unitPriceCents = (map["unitPriceCents"] as? Number)?.toLong() ?: 0L,
            lineTotalCents = (map["lineTotalCents"] as? Number)?.toLong() ?: 0L,
            note = map["note"] as? String ?: ""
        )
    }
}

/** Order statuses written by the server (functions/admin/orders.js). */
object OrderStatus {
    const val PLACED = "placed"
    const val DELIVERED = "delivered"
    const val CANCELLED = "cancelled"

    val ALL = listOf(
        PLACED, "confirmed", "preparing", "out_for_delivery", DELIVERED, CANCELLED
    )

    /** "out_for_delivery" -> "Out for delivery" */
    fun label(status: String): String =
        status.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

data class OrderSummary(
    /** Firestore document ID. Keep private to data operations; do not show it to customers. */
    val orderId: String,
    val status: String,
    val createdAtMillis: Long,
    val items: List<OrderLine>,
    /** Null for an old record that has no saved totals. */
    val totals: OrderTotals?,
    /** Immutable address submitted with this specific order, never the user's latest profile address. */
    val address: Address?,
    val deliveryInstructions: String,
    val orderNotes: String,
    /** Human-readable order number returned by the server, for example ORD-000123. */
    val displayOrderId: String = ""
) {
    /** Stable fallback for older records created before displayOrderId was introduced. */
    val displayNumber: String
        get() = displayOrderId.takeIf { it.isNotBlank() }
            ?: if (createdAtMillis > 0L) {
                "ORD-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(createdAtMillis))}"
            } else {
                "ORD-LEGACY"
            }
}

data class QuoteResult(val totals: OrderTotals, val etaMinutes: Int)

data class NotificationChannelResult(
    /** sent, not_configured, no_recipient, invalid_phone, failed, or unknown. */
    val status: String = "unknown",
    /** Masked destination returned by the server, such as u***@gmail.com or 0300*****67. */
    val destination: String = "",
    val detail: String = ""
)

data class OrderNotificationResult(
    val email: NotificationChannelResult = NotificationChannelResult(),
    val sms: NotificationChannelResult = NotificationChannelResult()
)

data class PlaceOrderResult(
    /** Internal Firestore document ID. Used for server-side identity/idempotency only. */
    val orderId: String,
    val totals: OrderTotals,
    val etaMinutes: Int,
    /** Customer-facing sequential order number. */
    val displayOrderId: String = "",
    /** Real email/SMS attempt results returned by the checkout server. */
    val notifications: OrderNotificationResult = OrderNotificationResult()
)
