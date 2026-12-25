package com.example.menu_app.network

import com.example.menu_app.BuildConfig
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {

    private val okHttpClient: OkHttpClient by lazy {

        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(120, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val retrofit: Retrofit by lazy {

        val baseUrl = BuildConfig.API_BASE_URL

        require(baseUrl.startsWith("https://")) {
            "Checkout API must use a secure HTTPS connection."
        }

        require(baseUrl.endsWith("/")) {
            "Checkout API base URL must end with a slash."
        }

        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(
                GsonConverterFactory.create()
            )
            .build()
    }

    val checkoutApi: CheckoutApi by lazy { retrofit.create(CheckoutApi::class.java) }

    val adminApi: AdminApi by lazy { retrofit.create(AdminApi::class.java) }
}