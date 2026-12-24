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
import com.example.menu_app.utils.PriceEstimator
import com.example.menu_app.utils.PricingRules
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import org.json.JSONObject
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class OrderRepository {


    fun quote(
        items: List<CartItem>,
        onResult: (Result<QuoteResult>) -> Unit
    ) {
        val payload = mapOf<String, Any?>(
            "items" to buildItems(items)
        )

        call("quoteOrder", payload) { result ->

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

        call("placeOrder", payload) { result ->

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
        name: String,
        payload: Map<String, Any?>,
        onResult: (Result<Map<String, Any?>>) -> Unit
    ) {

        val user = Backend.auth().currentUser

        if (user == null) {
            onResult(
                Result.failure(
                    IllegalStateException("Please log in first.")
                )
            )
            return
        }

        // Obtain the currently signed-in production Firebase ID token.
        user.getIdToken(false)
            .addOnSuccessListener { tokenResult ->

                val idToken = tokenResult.token

                if (idToken.isNullOrBlank()) {
                    onResult(
                        Result.failure(
                            IllegalStateException(
                                "Could not obtain your Firebase authentication token."
                            )
                        )
                    )
                    return@addOnSuccessListener
                }

                // Server authentication header.
                val authorization = "Bearer $idToken"

                // Select the correct REST endpoint.
                val request: Call<Map<String, Any?>> = when (name) {

                    "quoteOrder" -> {

                        ApiClient.checkoutApi.quoteOrder(
                            authorization = authorization,
                            payload = payload
                        )
                    }

                    "placeOrder" -> {

                        ApiClient.checkoutApi.placeOrder(
                            authorization = authorization,
                            payload = payload
                        )
                    }

                    else -> {

                        onResult(
                            Result.failure(
                                IllegalArgumentException(
                                    "Unknown checkout operation: $name"
                                )
                            )
                        )

                        return@addOnSuccessListener
                    }
                }

                // Execute the HTTP request asynchronously.
                request.enqueue(
                    object : Callback<Map<String, Any?>> {

                        override fun onResponse(
                            call: Call<Map<String, Any?>>,
                            response: Response<Map<String, Any?>>
                        ) {

                            if (!response.isSuccessful) {

                                val errorMessage = try {

                                    val errorBody =
                                        response.errorBody()?.string()

                                    val serverMessage =
                                        if (!errorBody.isNullOrBlank()) {
                                            JSONObject(errorBody)
                                                .optString("message")
                                        } else {
                                            ""
                                        }

                                    if (serverMessage.isNotBlank()) {
                                        "$serverMessage (HTTP ${response.code()})"
                                    } else {
                                        "Checkout failed with HTTP ${response.code()}."
                                    }

                                } catch (_: Exception) {

                                    "Checkout failed with HTTP ${response.code()}."
                                }

                                onResult(
                                    Result.failure(
                                        IOException(errorMessage)
                                    )
                                )

                                return
                            }

                            val responseData = response.body()

                            if (responseData == null) {

                                onResult(
                                    Result.failure(
                                        IOException(
                                            "The checkout server returned an empty response."
                                        )
                                    )
                                )

                            } else {

                                onResult(
                                    Result.success(responseData)
                                )
                            }
                        }

                        override fun onFailure(
                            call: Call<Map<String, Any?>>,
                            error: Throwable
                        ) {

                            onResult(Result.failure(error))
                        }
                    }
                )
            }
            .addOnFailureListener { error ->

                onResult(Result.failure(error))
            }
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
            .mapNotNull { raw ->

                val map = raw as? Map<*, *>
                    ?: return@mapNotNull null

                OrderLine(
                    menuItemId = map["menuItemId"] as? String ?: "",
                    name = map["name"] as? String ?: "",
                    quantity = (map["quantity"] as? Number)?.toInt() ?: 0,
                    unitPriceCents =
                        (map["unitPriceCents"] as? Number)?.toLong() ?: 0L,
                    lineTotalCents =
                        (map["lineTotalCents"] as? Number)?.toLong() ?: 0L,
                    note = map["note"] as? String ?: ""
                )
            }

        val createdAtMillis = getTimestamp("createdAt")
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
                        fullName = getString("fullName").orEmpty(),
                        phone = getString("phone").orEmpty(),
                        formattedAddress = text,
                        roadArea = text
                    )
                }
            }
            else -> null
        }

        return OrderSummary(
            orderId = id,
            status = getString("status") ?: "placed",
            createdAtMillis = createdAtMillis,
            items = lines,
            totals = parseTotals(get("totals")),
            address = orderAddress,
            deliveryInstructions =
                getString("deliveryInstructions").orEmpty(),
            orderNotes =
                getString("orderNotes").orEmpty(),
            displayOrderId = getString("displayOrderId").orEmpty()
        )
    }

    // ------------------------------------------------------------------------
    // Error messages
    // ------------------------------------------------------------------------

    companion object {

        fun describe(t: Throwable): String {

            return when (t) {

                is SocketTimeoutException ->
                    "The checkout server took too long to respond. Please try again."

                is UnknownHostException ->
                    "Cannot find the checkout server. Check your internet connection."

                is IOException ->
                    t.localizedMessage
                        ?: "A network error occurred. Please try again."

                else ->
                    t.localizedMessage
                        ?: t.message
                        ?: "Something went wrong."
            }
        }
    }
}