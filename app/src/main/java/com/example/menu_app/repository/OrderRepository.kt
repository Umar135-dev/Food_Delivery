package com.example.menu_app.repository

import com.example.menu_app.data.Address
import com.example.menu_app.data.Backend
import com.example.menu_app.data.CartItem
import com.example.menu_app.data.OrderLine
import com.example.menu_app.data.NotificationChannelResult
import com.example.menu_app.data.OrderNotificationResult
import com.example.menu_app.data.OrderSummary
import com.example.menu_app.data.OrderTotals
import com.example.menu_app.data.PlaceOrderResult
import com.example.menu_app.data.QuoteResult
import com.example.menu_app.network.ApiClient
import com.example.menu_app.network.authorizedRequest
import com.example.menu_app.utils.PriceEstimator
import com.example.menu_app.utils.PricingRules
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import retrofit2.Call
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import com.example.menu_app.network.ApiException
import com.example.menu_app.data.OrderStatus
import java.io.IOException
import java.net.SocketTimeoutException

class OrderRepository {


    fun quote(
        items: List<CartItem>,
        onResult: (Result<QuoteResult>) -> Unit
    ) {
        val payload = mapOf<String, Any?>(
            "items" to buildItems(items)
        )

        call(payload, ApiClient.checkoutApi::quoteOrder) { result ->

            onResult(
                result.mapCatching { data ->

                    updatePricingRules(data["pricing"])

                    QuoteResult(
                        totals = parseTotals(data["totals"]),
                        etaMinutes =
                            (data["etaMinutes"] as? Number)?.toInt() ?: 0
                    )
                }
            )
        }
    }


    fun placeOrder(
        items: List<CartItem>,
        address: Address,
        deliveryInstructions: String,
        orderNotes: String,
        clientRequestId: String,
        onResult: (Result<PlaceOrderResult>) -> Unit
    ) {

        val payload = mapOf<String, Any?>(
            "items" to buildItems(items),
            "address" to address.toRequestMap(),
            "deliveryInstructions" to deliveryInstructions,
            "orderNotes" to orderNotes,
            "clientRequestId" to clientRequestId
        )

        call(payload, ApiClient.checkoutApi::placeOrder) { result ->

            onResult(
                result.mapCatching { data ->

                    PlaceOrderResult(
                        orderId = data["orderId"] as? String
                            ?: error("Server did not return an order id."),

                        totals = parseTotals(data["totals"]),

                        etaMinutes =
                            (data["etaMinutes"] as? Number)?.toInt() ?: 0,

                        displayOrderId = (data["displayOrderId"] as? String)
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() }
                            ?: error(
                                "The checkout API is outdated: /placeOrder did not return displayOrderId. " +
                                        "Deploy the updated functions/index.js to the API_BASE_URL host, then retry checkout."
                            ),

                        notifications = parseOrderNotifications(data["notifications"])
                    )
                }
            )
        }
    }

    // ------------------------------------------------------------------------
    // Get orders
    // Newest orders first, from users/{uid}/orders
    // ------------------------------------------------------------------------

    fun getOrders(
        onResult: (Result<List<OrderSummary>>) -> Unit
    ) {

        val uid = Backend.auth().currentUser?.uid

        if (uid == null) {
            onResult(
                Result.failure(
                    IllegalStateException("Please log in first.")
                )
            )
            return
        }

        Backend.firestore()
            .collection("users")
            .document(uid)
            .collection("orders")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(50)
            .get()
            .addOnSuccessListener { snapshot ->

                onResult(
                    Result.success(
                        snapshot.documents.map { it.toOrder() }
                    )
                )
            }
            .addOnFailureListener { error ->

                onResult(Result.failure(error))
            }
    }

    // ------------------------------------------------------------------------
    // Build cart items
    // ------------------------------------------------------------------------

    private fun buildItems(
        items: List<CartItem>
    ): List<Map<String, Any>> {

        return items.map {
            mapOf(
                "id" to it.menuItemId,
                "quantity" to it.quantity,
                "note" to it.note
            )
        }
    }


    private fun call(
        payload: Map<String, Any?>,
        request: (String, Map<String, Any?>) -> Call<Map<String, Any?>>,
        onResult: (Result<Map<String, Any?>>) -> Unit
    ) = authorizedRequest("checkout", onResult) { authorization ->
        request(authorization, payload)
    }


    private fun parseOrderNotifications(raw: Any?): OrderNotificationResult {
        val map = raw as? Map<*, *> ?: return OrderNotificationResult()

        fun parseChannel(key: String): NotificationChannelResult {
            val channel = map[key] as? Map<*, *> ?: return NotificationChannelResult()
            return NotificationChannelResult(
                status = (channel["status"] as? String)?.trim()?.lowercase().orEmpty()
                    .ifBlank { "unknown" },
                destination = (channel["destination"] as? String).orEmpty(),
                detail = (channel["detail"] as? String).orEmpty()
            )
        }

        return OrderNotificationResult(
            email = parseChannel("email"),
            sms = parseChannel("sms")
        )
    }

    /** Keeps the on-screen estimate in step with the server. Older servers send no pricing. */
    private fun updatePricingRules(raw: Any?) {
        val map = raw as? Map<*, *> ?: return

        PriceEstimator.rules = PricingRules(
            deliveryFeePaisa = (map["deliveryFeeCents"] as? Number)?.toLong() ?: return,
            freeDeliveryFromPaisa = (map["freeDeliveryFromCents"] as? Number)?.toLong() ?: return,
            taxPercent = (map["taxPercent"] as? Number)?.toDouble() ?: return
        )
    }

    // ------------------------------------------------------------------------
    // Parse order totals
    // ------------------------------------------------------------------------

    private fun parseTotals(raw: Any?): OrderTotals {

        val map = raw as? Map<*, *>
            ?: error("Server response is missing order totals.")

        fun number(key: String): Long {

            return (map[key] as? Number)?.toLong()
                ?: error("Server response is missing $key.")
        }

        return OrderTotals(
            subtotalCents = number("subtotalCents"),
            deliveryCents = number("deliveryCents"),
            taxCents = number("taxCents"),
            totalCents = number("totalCents")
        )
    }

    // ------------------------------------------------------------------------
    // Convert Firestore documents into OrderSummary
    // ------------------------------------------------------------------------

    private fun DocumentSnapshot.toOrder(): OrderSummary {

        val lines = (get("items") as? List<*>)
            .orEmpty()
            .mapNotNull { raw -> (raw as? Map<*, *>)?.let(OrderLine::fromMap) }

        // Old records can miss fields or hold another type; one of them must not hide the others.
        fun text(field: String): String = (get(field) as? String).orEmpty()

        val createdAtMillis = (get("createdAt") as? Timestamp)
            ?.toDate()?.time ?: 0L

        // Read the immutable per-order snapshot first. The legacy "address" field
        // remains a fallback for orders created before addressSnapshot was added.
        val rawAddress = get("addressSnapshot")
            ?: get("address")
            ?: get("deliveryAddress")
        val orderAddress = when (rawAddress) {
            is Map<*, *> -> Address.fromMap(rawAddress)
            is String -> {
                val text = rawAddress.trim()
                // Older builds sometimes stored an address document ID instead of
                // an address snapshot. Never display that random ID as a street address.
                val looksLikeDocumentId = text.startsWith("#") ||
                        text.matches(Regex("^[A-Za-z0-9_-]{16,}$"))
                if (text.isBlank() || looksLikeDocumentId) {
                    null
                } else {
                    Address(
                        fullName = text("fullName"),
                        phone = text("phone"),
                        formattedAddress = text,
                        roadArea = text
                    )
                }
            }
            else -> null
        }

        return OrderSummary(
            orderId = id,
            status = text("status").ifBlank { OrderStatus.PLACED },
            createdAtMillis = createdAtMillis,
            items = lines,
            totals = runCatching { parseTotals(get("totals")) }.getOrNull(),
            address = orderAddress,
            deliveryInstructions =
                text("deliveryInstructions"),
            orderNotes =
                text("orderNotes"),
            displayOrderId = text("displayOrderId")
        )
    }

    // ------------------------------------------------------------------------
    // Error messages
    // ------------------------------------------------------------------------

    companion object {

        fun describe(t: Throwable): String {

            return when (t) {

                is ApiException ->
                    t.serverMessage.ifBlank {
                        "The server could not complete this (HTTP ${t.code}). Please try again."
                    }

                is SocketTimeoutException ->
                    "The server took too long to respond. Please try again."

                is IOException, is FirebaseNetworkException ->
                    "Could not reach the server. Check your internet connection."

                is FirebaseFirestoreException ->
                    if (t.code == FirebaseFirestoreException.Code.UNAVAILABLE) {
                        "Check your internet connection and try again."
                    } else {
                        "Something went wrong. Please try again."
                    }

                // Written by this app, for example "This item is no longer on the menu."
                is IllegalStateException ->
                    t.message ?: "Something went wrong. Please try again."

                else ->
                    "Something went wrong. Please try again."
            }
        }
    }
}