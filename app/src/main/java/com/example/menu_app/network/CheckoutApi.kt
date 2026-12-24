package com.example.menu_app.network

import kotlin.jvm.JvmSuppressWildcards

import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

interface CheckoutApi {

    /**
     * Calculate checkout totals.
     * Endpoint: POST /quoteOrder
     */
    @POST("quoteOrder")
    fun quoteOrder(
        @Header("Authorization") authorization: String,
        @Body payload: Map<String, @JvmSuppressWildcards Any?>
    ): Call<Map<String, Any?>>

    /**
     * Submit a customer order.
     * Endpoint: POST /placeOrder
     */
    @POST("placeOrder")
    fun placeOrder(
        @Header("Authorization") authorization: String,
        @Body payload: Map<String, @JvmSuppressWildcards Any?>
    ): Call<Map<String, Any?>>
}