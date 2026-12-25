package com.example.menu_app.network

import com.example.menu_app.data.AdminAuditPage
import com.example.menu_app.data.AdminCategoryList
import com.example.menu_app.data.AdminOrderPage
import com.example.menu_app.data.AdminOrderResponse
import com.example.menu_app.data.AdminStatus
import com.example.menu_app.data.UploadedImage
import kotlin.jvm.JvmSuppressWildcards
import okhttp3.RequestBody
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/** Administrator endpoints (functions/admin). The server refuses anyone who is not an admin. */
@JvmSuppressWildcards
interface AdminApi {

    @GET("admin/me")
    fun me(@Header("Authorization") authorization: String): Call<AdminStatus>

    @POST("admin/menu")
    fun createItem(
        @Header("Authorization") authorization: String,
        @Body fields: Map<String, Any>
    ): Call<Map<String, Any?>>

    @PATCH("admin/menu/{id}")
    fun updateItem(
        @Header("Authorization") authorization: String,
        @Path("id") id: String,
        @Body fields: Map<String, Any>
    ): Call<Map<String, Any?>>

    @DELETE("admin/menu/{id}")
    fun archiveItem(
        @Header("Authorization") authorization: String,
        @Path("id") id: String
    ): Call<Map<String, Any?>>

    @POST("admin/menu/{id}/restore")
    fun restoreItem(
        @Header("Authorization") authorization: String,
        @Path("id") id: String
    ): Call<Map<String, Any?>>

    @POST("admin/images")
    fun uploadImage(
        @Header("Authorization") authorization: String,
        @Body image: RequestBody
    ): Call<UploadedImage>

    @GET("admin/categories")
    fun categories(@Header("Authorization") authorization: String): Call<AdminCategoryList>

    @POST("admin/categories")
    fun createCategory(
        @Header("Authorization") authorization: String,
        @Body fields: Map<String, Any>
    ): Call<Map<String, Any?>>

    @PATCH("admin/categories/{name}")
    fun updateCategory(
        @Header("Authorization") authorization: String,
        @Path("name") name: String,
        @Body fields: Map<String, Any>
    ): Call<Map<String, Any?>>

    @DELETE("admin/categories/{name}")
    fun deleteCategory(
        @Header("Authorization") authorization: String,
        @Path("name") name: String
    ): Call<Map<String, Any?>>

    @GET("admin/orders")
    fun orders(
        @Header("Authorization") authorization: String,
        @Query("status") status: String?,
        @Query("limit") limit: Int,
        @Query("after") after: String?
    ): Call<AdminOrderPage>

    @GET("admin/orders/{uid}/{orderId}")
    fun order(
        @Header("Authorization") authorization: String,
        @Path("uid") uid: String,
        @Path("orderId") orderId: String
    ): Call<AdminOrderResponse>

    @PATCH("admin/orders/{uid}/{orderId}")
    fun updateOrder(
        @Header("Authorization") authorization: String,
        @Path("uid") uid: String,
        @Path("orderId") orderId: String,
        @Body fields: Map<String, Any>
    ): Call<AdminOrderResponse>

    @GET("admin/audit")
    fun audit(
        @Header("Authorization") authorization: String,
        @Query("limit") limit: Int
    ): Call<AdminAuditPage>
}
