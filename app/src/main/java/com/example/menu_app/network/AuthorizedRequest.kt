package com.example.menu_app.network

import com.example.menu_app.data.Backend
import org.json.JSONObject
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.io.IOException

/** The server answered with an error. [serverMessage] is its own explanation, or blank. */
class ApiException(
    val code: Int,
    val serverMessage: String,
    message: String
) : IOException(message)

/**
 * Runs one server request as the signed-in user. The server checks the ID token on every
 * request. [server] names the server in error messages, for example "checkout".
 */
fun <T : Any> authorizedRequest(
    server: String,
    onResult: (Result<T>) -> Unit,
    request: (authorization: String) -> Call<T>
) {
    val user = Backend.auth().currentUser

    if (user == null) {
        onResult(Result.failure(IllegalStateException("Please log in first.")))
        return
    }

    user.getIdToken(false)
        .addOnSuccessListener { tokenResult ->
            val idToken = tokenResult.token

            if (idToken.isNullOrBlank()) {
                onResult(
                    Result.failure(
                        IllegalStateException("Could not obtain your Firebase authentication token.")
                    )
                )
                return@addOnSuccessListener
            }

            request("Bearer $idToken").enqueue(object : Callback<T> {
                override fun onResponse(call: Call<T>, response: Response<T>) {
                    val body = response.body()

                    onResult(
                        when {
                            !response.isSuccessful -> Result.failure(response.toException(server))
                            body == null -> Result.failure(
                                IOException("The $server server returned an empty response.")
                            )
                            else -> Result.success(body)
                        }
                    )
                }

                override fun onFailure(call: Call<T>, error: Throwable) {
                    onResult(Result.failure(error))
                }
            })
        }
        .addOnFailureListener { onResult(Result.failure(it)) }
}

private fun Response<*>.toException(server: String): ApiException {
    val serverMessage = try {
        JSONObject(errorBody()?.string().orEmpty()).optString("message")
    } catch (_: Exception) {
        ""
    }

    return ApiException(
        code = code(),
        serverMessage = serverMessage,
        message = if (serverMessage.isNotBlank()) {
            "$serverMessage (HTTP ${code()})"
        } else {
            "${server.replaceFirstChar { it.uppercase() }} failed with HTTP ${code()}."
        }
    )
}
