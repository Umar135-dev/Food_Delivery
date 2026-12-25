package com.example.menu_app.data

// Responses of the administrator endpoints. Menu items use the shared MenuItem.

data class AdminStatus(val admin: Boolean)

data class UploadedImage(val imageUrl: String)

data class AdminCategoryList(val categories: List<AdminCategory>)

data class AdminCategory(
    val name: String,
    /** False means closed to new items. Existing items stay on the menu. */
    val active: Boolean,
    val itemCount: Int,
    val archivedItemCount: Int
) {
    val isEmpty: Boolean get() = itemCount + archivedItemCount == 0
}

data class AdminOrderPage(val orders: List<AdminOrder>, val next: String?)

data class AdminOrderResponse(val order: AdminOrder)

/** The list sends the first block only; details are present after opening an order. */
data class AdminOrder(
    val uid: String,
    val orderId: String,
    val displayOrderId: String,
    val status: String,
    val createdAt: Long?,
    val customerName: String,
    val itemCount: Int,
    val totals: OrderTotals?,

    val items: List<Map<String, Any?>>?,
    val address: Map<String, Any?>?,
    val deliveryInstructions: String?,
    val orderNotes: String?,
    val statusHistory: List<AdminOrderStep>?,
    /** Decided by the server, so the app never offers a step it would refuse. */
    val nextStatuses: List<String>?
) {
    val lines: List<OrderLine> get() = items.orEmpty().map(OrderLine::fromMap)
}

data class AdminOrderStep(val status: String, val at: Long?)

data class AdminAuditPage(val records: List<AdminAuditRecord>)

data class AdminAuditRecord(
    val id: String,
    val action: String,
    val resourceType: String,
    val resourceId: String,
    val changes: Map<String, Any?>?,
    val createdAt: Long?
)
