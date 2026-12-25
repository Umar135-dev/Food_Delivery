package com.example.menu_app.activities

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.updateLayoutParams
import com.example.menu_app.R
import com.example.menu_app.data.Backend
import com.example.menu_app.utils.applySystemBarInsets
import com.example.menu_app.utils.enableBrandEdgeToEdge
import com.google.firebase.auth.FirebaseUser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ProfileActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableBrandEdgeToEdge()
        setContentView(R.layout.activity_profile)
        applySystemBarInsets()

        // With very large text the name no longer fits beside the picture, so it goes below it.
        if (resources.configuration.run { screenWidthDp / fontScale } < 200) {
            findViewById<LinearLayout>(R.id.profileHeader).orientation = LinearLayout.VERTICAL
            findViewById<View>(R.id.profileHeaderText).updateLayoutParams<LinearLayout.LayoutParams> {
                width = LinearLayout.LayoutParams.MATCH_PARENT
                weight = 0f
                marginStart = 0
                topMargin = resources.getDimensionPixelSize(R.dimen.space_md)
            }
        }

        // Use the same configured Firebase Auth instance as the rest of the app.
        val user = Backend.auth().currentUser

        // Initialize profile views.
        val tvProfileName = findViewById<TextView>(R.id.tvProfileName)
        val tvProfileEmail = findViewById<TextView>(R.id.tvProfileEmail)

        val tvNameValue = findViewById<TextView>(R.id.tvNameValue)
        val tvEmailValue = findViewById<TextView>(R.id.tvEmailValue)
        val tvPhoneValue = findViewById<TextView>(R.id.tvPhoneValue)

        val tvVerificationStatus =
            findViewById<TextView>(R.id.tvVerificationStatus)

        val tvVerificationDescription =
            findViewById<TextView>(R.id.tvVerificationDescription)

        val tvProviderValue = findViewById<TextView>(R.id.tvProviderValue)
        val tvMemberSinceValue =
            findViewById<TextView>(R.id.tvMemberSinceValue)

        // Load Firebase user information.
        displayUserInformation(
            user = user,
            tvProfileName = tvProfileName,
            tvProfileEmail = tvProfileEmail,
            tvNameValue = tvNameValue,
            tvEmailValue = tvEmailValue,
            tvPhoneValue = tvPhoneValue,
            tvVerificationStatus = tvVerificationStatus,
            tvVerificationDescription = tvVerificationDescription,
            tvProviderValue = tvProviderValue,
            tvMemberSinceValue = tvMemberSinceValue
        )

        // Back button.
        findViewById<View>(R.id.btnBack).setOnClickListener {
            finish()
        }
    }

    private fun displayUserInformation(
        user: FirebaseUser?,
        tvProfileName: TextView,
        tvProfileEmail: TextView,
        tvNameValue: TextView,
        tvEmailValue: TextView,
        tvPhoneValue: TextView,
        tvVerificationStatus: TextView,
        tvVerificationDescription: TextView,
        tvProviderValue: TextView,
        tvMemberSinceValue: TextView
    ) {

        // Full name.
        val name = user?.displayName
            ?.takeIf { it.isNotBlank() }
            ?: "Name not added"

        // Email address.
        val email = user?.email
            ?.takeIf { it.isNotBlank() }
            ?: "No email available"

        // Phone number.
        val phone = user?.phoneNumber
            ?.takeIf { it.isNotBlank() }
            ?: "Not added"

        tvProfileName.text = name
        tvProfileEmail.text = email

        tvNameValue.text = name
        tvEmailValue.text = email
        tvPhoneValue.text = phone

        // Email verification status.
        when {
            user == null -> {
                tvVerificationStatus.text = "Not signed in"
                tvVerificationStatus.setTextColor(
                    ContextCompat.getColor(this, R.color.text_secondary)
                )
                tvVerificationDescription.text =
                    "Sign in to view your account verification status."
            }

            user.isEmailVerified -> {
                tvVerificationStatus.text = "Verified"
                tvVerificationStatus.setTextColor(
                    ContextCompat.getColor(this, R.color.status_success)
                )
                tvVerificationDescription.text =
                    "Your email address has been successfully verified."
            }

            else -> {
                tvVerificationStatus.text = "Not verified"
                tvVerificationStatus.setTextColor(
                    ContextCompat.getColor(this, R.color.status_warning)
                )
                tvVerificationDescription.text =
                    "Please verify your email address to help secure your account."
            }
        }

        // Sign-in provider.
        val providers = user?.providerData
            ?.mapNotNull { profile ->
                when (profile.providerId) {
                    "password" -> "Email and Password"
                    "google.com" -> "Google"
                    "phone" -> "Phone"
                    "facebook.com" -> "Facebook"
                    "apple.com" -> "Apple"
                    else -> null
                }
            }
            ?.distinct()
            ?.joinToString(", ")
            ?.takeIf { it.isNotBlank() }
            ?: "Not available"

        tvProviderValue.text = providers

        // Account creation date.
        val creationTimestamp = user?.metadata?.creationTimestamp

        val memberSince = if (
            creationTimestamp != null && creationTimestamp > 0L
        ) {
            SimpleDateFormat(
                "dd MMM yyyy",
                Locale.getDefault()
            ).format(Date(creationTimestamp))
        } else {
            "Not available"
        }

        tvMemberSinceValue.text = memberSince
    }
}
