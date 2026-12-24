package com.example.menu_app.activities

import android.content.Intent
import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.lifecycleScope
import com.example.menu_app.R
import com.example.menu_app.auth.UserManager
import com.example.menu_app.databinding.ActivityAuthBinding
import com.example.menu_app.utils.addSpringTouchEffect
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.launch

class AuthActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAuthBinding

    private val firebaseAuth by lazy {
        com.example.menu_app.data.Backend.auth()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // If a session already exists, skip the login screen.
        if (UserManager.isUserLoggedIn()) {
            navigateToDashboard()
            return
        }

        binding = ActivityAuthBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // ------------------------------------------------------------
        // Style the Sign Up footer text
        // ------------------------------------------------------------

        val footerText = "Don't have an account? Sign Up"
        val spannable = SpannableString(footerText)

        val signUpStart = footerText.indexOf("Sign Up")
        val signUpEnd = signUpStart + "Sign Up".length

        // Apply grey color to the complete footer.
        spannable.setSpan(
            ForegroundColorSpan(Color.parseColor("#555555")),
            0,
            footerText.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )

        // Apply a distinct color only to Sign Up.
        spannable.setSpan(
            ForegroundColorSpan(Color.parseColor("#A66F00")),
            signUpStart,
            signUpEnd,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )

        binding.tvToggleAuthMode.setText(
            spannable,
            TextView.BufferType.SPANNABLE
        )

        // ------------------------------------------------------------
        // Button effects
        // ------------------------------------------------------------

        binding.btnSubmitAuth.addSpringTouchEffect()

        // Google sign-in
        binding.btnGoogle.setOnClickListener {
            signInWithGoogle()
        }

        // Open the register screen
        binding.tvToggleAuthMode.setOnClickListener {
            startActivity(Intent(this, ActivityRegister::class.java))
        }

        // ------------------------------------------------------------
        // Email and password sign-in
        // ------------------------------------------------------------

        binding.btnSubmitAuth.setOnClickListener {
            val email = binding.etEmail.text.toString().trim()
            val password = binding.etPassword.text.toString().trim()

            if (email.isEmpty() || password.isEmpty()) {
                Toast.makeText(
                    this,
                    "Please fill out all fields!",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            setLoadingState(true)

            firebaseAuth.signInWithEmailAndPassword(email, password)
                .addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        val user = firebaseAuth.currentUser

                        if (user != null) {
                            user.reload().addOnCompleteListener {
                                setLoadingState(false)

                                if (user.isEmailVerified) {
                                    navigateToDashboard()
                                } else {
                                    firebaseAuth.signOut()

                                    Toast.makeText(
                                        this,
                                        "Please verify your email first, then log in.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        } else {
                            setLoadingState(false)
                            navigateToDashboard()
                        }
                    } else {
                        setLoadingState(false)

                        Toast.makeText(
                            this,
                            "Authentication Failed: ${task.exception?.message}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
        }

        // ------------------------------------------------------------
        // Password reset
        // ------------------------------------------------------------

        binding.tvForgotPassword.setOnClickListener {
            val email = binding.etEmail.text.toString().trim()

            if (email.isEmpty()) {
                Toast.makeText(
                    this,
                    "Please enter your email to reset password!",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            firebaseAuth.sendPasswordResetEmail(email)
                .addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        Toast.makeText(
                            this,
                            "Password reset email sent. Check your inbox.",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            this,
                            task.exception?.localizedMessage
                                ?: "Could not send reset email.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
        }
    }

    // ------------------------------------------------------------
    // Google sign-in
    // ------------------------------------------------------------

    private fun signInWithGoogle() {
        setGoogleLoadingState(true)

        lifecycleScope.launch {
            try {
                val credentialManager =
                    CredentialManager.create(this@AuthActivity)

                // Dedicated Google sign-in flow for the Google button.
                val googleOption = GetSignInWithGoogleOption.Builder(
                    getString(R.string.default_web_client_id)
                ).build()

                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(googleOption)
                    .build()

                val result = credentialManager.getCredential(
                    context = this@AuthActivity,
                    request = request
                )

                val credential = result.credential

                if (
                    credential is CustomCredential &&
                    credential.type ==
                    GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    val googleCredential =
                        GoogleIdTokenCredential.createFrom(credential.data)

                    Log.d(TAG, "Google ID token received successfully")

                    firebaseAuthWithGoogle(googleCredential.idToken)
                } else {
                    setGoogleLoadingState(false)

                    Log.e(
                        TAG,
                        "Unexpected credential type: ${credential::class.java.name}"
                    )

                    Toast.makeText(
                        this@AuthActivity,
                        "Unable to retrieve Google account credentials.",
                        Toast.LENGTH_LONG
                    ).show()
                }

            } catch (e: GetCredentialCancellationException) {
                setGoogleLoadingState(false)
                Log.d(TAG, "Google sign-in cancelled")

            } catch (e: NoCredentialException) {
                setGoogleLoadingState(false)

                Log.e(TAG, "No Google credential available: ${e.type}", e)

                Toast.makeText(
                    this@AuthActivity,
                    "No Google credential available. Please check your Google account and try again.",
                    Toast.LENGTH_LONG
                ).show()

            } catch (e: GetCredentialException) {
                setGoogleLoadingState(false)

                Log.e(TAG, "Google Credential Manager error: ${e.type}", e)

                Toast.makeText(
                    this@AuthActivity,
                    "Google sign-in error: ${e.localizedMessage}",
                    Toast.LENGTH_LONG
                ).show()

            } catch (e: Exception) {
                setGoogleLoadingState(false)

                Log.e(TAG, "Unexpected Google sign-in error", e)

                Toast.makeText(
                    this@AuthActivity,
                    "Something went wrong during Google sign-in.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun firebaseAuthWithGoogle(idToken: String) {
        val firebaseCredential = GoogleAuthProvider.getCredential(idToken, null)

        firebaseAuth.signInWithCredential(firebaseCredential)
            .addOnCompleteListener(this) { task ->
                setGoogleLoadingState(false)

                if (task.isSuccessful) {
                    Toast.makeText(
                        this,
                        "Google sign-in successful!",
                        Toast.LENGTH_SHORT
                    ).show()

                    navigateToDashboard()
                } else {
                    Log.e(TAG, "Firebase sign-in failed", task.exception)

                    Toast.makeText(
                        this,
                        task.exception?.localizedMessage
                            ?: "Firebase authentication failed.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
    }

    // ------------------------------------------------------------
    // UI state
    // ------------------------------------------------------------

    private fun setGoogleLoadingState(isLoading: Boolean) {
        binding.authProgressBar.visibility =
            if (isLoading) View.VISIBLE else View.GONE

        binding.btnGoogle.isEnabled = !isLoading
        binding.btnSubmitAuth.isEnabled = !isLoading
        binding.tvToggleAuthMode.isEnabled = !isLoading
        binding.tvForgotPassword.isEnabled = !isLoading
    }

    private fun setLoadingState(isLoading: Boolean) {
        binding.authProgressBar.visibility =
            if (isLoading) View.VISIBLE else View.GONE

        binding.btnSubmitAuth.visibility =
            if (isLoading) View.INVISIBLE else View.VISIBLE
    }

    private fun navigateToDashboard() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private companion object {
        const val TAG = "GoogleSignIn"
    }
}