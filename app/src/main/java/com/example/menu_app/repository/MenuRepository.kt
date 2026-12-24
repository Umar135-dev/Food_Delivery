package com.example.menu_app.repository

import com.example.menu_app.data.Backend
import com.example.menu_app.data.MenuItem
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration

class MenuRepository {
    private val db get() = Backend.firestore()

    fun getItem(id: String, onResult: (Result<MenuItem>) -> Unit) {
        db.collection("menu").document(id).get()
            .addOnSuccessListener { doc ->
                if (doc.exists()) {
                    onResult(Result.success(doc.toMenuItem()))
                } else {
                    onResult(Result.failure(IllegalStateException("This item is no longer on the menu.")))
                }
            }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    fun getItems(ids: List<String>, onResult: (Result<Map<String, MenuItem>>) -> Unit) {
        if (ids.isEmpty()) {
            onResult(Result.success(emptyMap()))
            return
        }

        val tasks = ids.distinct().map { db.collection("menu").document(it).get() }
        Tasks.whenAllSuccess<DocumentSnapshot>(tasks)
            .addOnSuccessListener { docs ->
                val map = docs.filter { it.exists() }.associate { it.id to it.toMenuItem() }
                onResult(Result.success(map))
            }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    /** Listens for menu updates so food and drink prices/availability stay current. */
    fun listenMenu(onResult: (Result<List<MenuItem>>) -> Unit): ListenerRegistration {
        return db.collection("menu").addSnapshotListener { snapshot, error ->
            if (error != null) {
                onResult(Result.failure(error))
                return@addSnapshotListener
            }

            val items = snapshot?.documents.orEmpty()
                .filter { it.exists() }
                .map { it.toMenuItem() }
                .filter { it.name.isNotBlank() }

            onResult(Result.success(items))
        }
    }

    /**
     * Firestore `price` is the canonical amount in PKR rupees. It may be a
     * whole value (for example 650) or a decimal value (for example 650.50).
     * `priceCents` is only a compatibility fallback for older documents that
     * do not contain a valid `price` field.
     */
    private fun DocumentSnapshot.readPriceInRupees(): Double {
        val rawPrice = get("price")
        val rupees = when (rawPrice) {
            is Number -> rawPrice.toDouble()
            is String -> rawPrice
                .replace(",", "")
                .replace(Regex("[^0-9.\\-]"), "")
                .toDoubleOrNull()
            else -> null
        }

        if (rupees != null && rupees.isFinite() && rupees >= 0.0) {
            return rupees
        }

        val rawLegacyPaisa = get("priceCents")
        val legacyPaisa = when (rawLegacyPaisa) {
            is Number -> rawLegacyPaisa.toDouble()
            is String -> rawLegacyPaisa.trim().toDoubleOrNull()
            else -> null
        }

        if (legacyPaisa != null && legacyPaisa.isFinite() && legacyPaisa >= 0.0) {
            return legacyPaisa / 100.0
        }

        return 0.0
    }

    private fun DocumentSnapshot.toMenuItem(): MenuItem {
        val rawCategory = getString("category")?.trim().orEmpty()
        val resolvedCategory = when {
            id.lowercase() in DRINK_IDS -> "Drinks"
            rawCategory.equals("drink", ignoreCase = true) -> "Drinks"
            rawCategory.equals("drinks", ignoreCase = true) -> "Drinks"
            rawCategory.equals("beverage", ignoreCase = true) -> "Drinks"
            rawCategory.equals("beverages", ignoreCase = true) -> "Drinks"
            rawCategory.isNotBlank() -> rawCategory
            else -> "Food"
        }

        return MenuItem(
            id = id,
            name = getString("name").orEmpty(),
            subtitle = getString("subtitle").orEmpty(),
            description = getString("description").orEmpty(),
            price = readPriceInRupees(),
            rating = getDouble("rating") ?: 0.0,
            imageUrl = getString("imageUrl").orEmpty(),
            available = getBoolean("available") ?: false,
            maxQuantity = (getLong("maxQuantity") ?: 10L).toInt(),
//            category = resolvedCategory
        )
    }

    private companion object {
        val DRINK_IDS = setOf("coca_cola", "mirinda", "pepsi")
    }
}