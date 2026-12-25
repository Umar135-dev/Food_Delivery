package com.example.menu_app.repository

import com.example.menu_app.data.AdminAuditRecord
import com.example.menu_app.data.AdminCategory
import com.example.menu_app.data.AdminOrder
import com.example.menu_app.data.AdminOrderPage
import com.example.menu_app.network.AdminApi
import com.example.menu_app.network.ApiClient
import com.example.menu_app.network.ApiException
import com.example.menu_app.network.authorizedRequest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink
import retrofit2.Call
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * Administrator operations. Every change goes through the server, which checks the admin role
 * itself; nothing here writes to Firestore. The live menu is read with [MenuRepository].
 */
class AdminRepository {

    fun verifyAccess(onResult: (Result<Boolean>) -> Unit) =
        send({ me(it) }) { result -> onResult(result.map { it.admin }) }

    fun createItem(fields: Map<String, Any>, onResult: (Result<Unit>) -> Unit) =
        send({ createItem(it, fields) }, onResult.ignoringBody())

    fun updateItem(id: String, fields: Map<String, Any>, onResult: (Result<Unit>) -> Unit) =
        send({ updateItem(it, id, fields) }, onResult.ignoringBody())

    fun archiveItem(id: String, onResult: (Result<Unit>) -> Unit) =
        send({ archiveItem(it, id) }, onResult.ignoringBody())

    fun restoreItem(id: String, onResult: (Result<Unit>) -> Unit) =
        send({ restoreItem(it, id) }, onResult.ignoringBody())

    /** Returns the image's https address. [onProgress] gets 0-100 on a background thread. */
    fun uploadImage(jpeg: ByteArray, onProgress: (Int) -> Unit, onResult: (Result<String>) -> Unit) =
        send({ uploadImage(it, ProgressBody(jpeg, onProgress)) }) { result ->
            onResult(result.map { it.imageUrl })
        }

    fun getCategories(onResult: (Result<List<AdminCategory>>) -> Unit) =
        send({ categories(it) }) { result -> onResult(result.map { it.categories }) }

    fun createCategory(name: String, onResult: (Result<Unit>) -> Unit) =
        send({ createCategory(it, mapOf("name" to name)) }, onResult.ignoringBody())

    fun renameCategory(name: String, newName: String, onResult: (Result<Unit>) -> Unit) =
        send({ updateCategory(it, name, mapOf("name" to newName)) }, onResult.ignoringBody())

    fun setCategoryActive(name: String, active: Boolean, onResult: (Result<Unit>) -> Unit) =
        send({ updateCategory(it, name, mapOf("active" to active)) }, onResult.ignoringBody())

    fun deleteCategory(name: String, onResult: (Result<Unit>) -> Unit) =
        send({ deleteCategory(it, name) }, onResult.ignoringBody())

    fun getOrders(
        status: String?,
        after: String?,
        limit: Int = 25,
        onResult: (Result<AdminOrderPage>) -> Unit
    ) = send({ orders(it, status, limit, after) }, onResult)

    fun getOrder(uid: String, orderId: String, onResult: (Result<AdminOrder>) -> Unit) =
        send({ order(it, uid, orderId) }) { result -> onResult(result.map { it.order }) }

    fun setOrderStatus(
        uid: String,
        orderId: String,
        status: String,
        onResult: (Result<AdminOrder>) -> Unit
    ) = send({ updateOrder(it, uid, orderId, mapOf("status" to status)) }) { result ->
        onResult(result.map { it.order })
    }

    fun getAudit(limit: Int, onResult: (Result<List<AdminAuditRecord>>) -> Unit) =
        send({ audit(it, limit) }) { result -> onResult(result.map { it.records }) }

    private fun <T : Any> send(
        request: AdminApi.(authorization: String) -> Call<T>,
        onResult: (Result<T>) -> Unit
    ) = authorizedRequest("admin", onResult) { ApiClient.adminApi.request(it) }

    private fun ((Result<Unit>) -> Unit).ignoringBody(): (Result<Map<String, Any?>>) -> Unit =
        { result -> this(result.map { }) }

    private class ProgressBody(
        private val bytes: ByteArray,
        private val onProgress: (Int) -> Unit
    ) : RequestBody() {
        override fun contentType() = "image/jpeg".toMediaType()
        override fun contentLength() = bytes.size.toLong()

        override fun writeTo(sink: BufferedSink) {
            var sent = 0
            while (sent < bytes.size) {
                val count = minOf(16 * 1024, bytes.size - sent)
                sink.write(bytes, sent, count)
                sink.flush()
                sent += count
                onProgress((sent * 100L / bytes.size).toInt())
            }
        }
    }

    companion object {
        /** The server no longer accepts this account as an administrator. */
        fun isAccessError(error: Throwable): Boolean =
            (error is ApiException && error.code in listOf(401, 403)) ||
                    error is IllegalStateException

        fun describe(error: Throwable): String = when (error) {
            is ApiException -> error.serverMessage.ifBlank {
                "The server could not complete this (HTTP ${error.code}). Please try again."
            }
            is SocketTimeoutException -> "The server took too long to answer. Please try again."
            is IOException -> "Could not reach the server. Check your internet connection."
            else -> "Something went wrong. Please try again."
        }
    }
}
