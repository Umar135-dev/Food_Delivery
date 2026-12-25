package com.example.menu_app.activities

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.example.menu_app.R
import com.example.menu_app.data.Backend
import com.example.menu_app.databinding.ActivityProfileBinding
import com.example.menu_app.utils.applySystemBarInsets
import com.example.menu_app.utils.confirmLogout
import com.example.menu_app.utils.enableBrandEdgeToEdge
import com.example.menu_app.utils.stackForLargeText
import com.google.firebase.auth.FirebaseUser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ProfileActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProfileBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableBrandEdgeToEdge()
        binding = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(bottomId = R.id.scrollContent)

        binding.profileHeader.stackForLargeText(binding.profileHeaderText)

        showUser(Backend.auth().currentUser)

        binding.btnBack.setOnClickListener { finish() }
        binding.btnOrders.setOnClickListener {
            startActivity(Intent(this, OrderHistoryActivity::class.java))
        }
        binding.btnLogout.setOnClickListener { confirmLogout() }
    }

    private fun showUser(user: FirebaseUser?) {
        binding.tvProfileName.text =
            user?.displayName?.takeIf { it.isNotBlank() } ?: getString(R.string.profile_no_name)
        binding.tvProfileEmail.text =
            user?.email?.takeIf { it.isNotBlank() } ?: getString(R.string.profile_no_email)

        val verified = user?.isEmailVerified == true
        binding.tvVerificationStatus.setText(
            if (verified) R.string.profile_verified else R.string.profile_not_verified
        )
        binding.tvVerificationStatus.setTextColor(
            ContextCompat.getColor(this, if (verified) R.color.status_success else R.color.status_warning)
        )
        binding.tvVerificationStatus.backgroundTintList = ColorStateList.valueOf(
            ContextCompat.getColor(this, if (verified) R.color.surface_success else R.color.surface_highlight)
        )
        binding.tvVerificationDescription.isVisible = !verified

        // Only accounts that signed in with a phone number have one.
        binding.phoneRow.isVisible = !user?.phoneNumber.isNullOrBlank()
        binding.tvPhoneValue.text = user?.phoneNumber

        binding.tvProviderValue.text = user?.providerData.orEmpty()
            .mapNotNull {
                when (it.providerId) {
                    "password" -> getString(R.string.profile_provider_password)
                    "google.com" -> getString(R.string.profile_provider_google)
                    "phone" -> getString(R.string.profile_provider_phone)
                    else -> null
                }
            }
            .distinct()
            .joinToString(", ")
            .ifBlank { getString(R.string.profile_not_available) }

        val created = user?.metadata?.creationTimestamp ?: 0L
        binding.tvMemberSinceValue.text =
            if (created > 0L) SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(created))
            else getString(R.string.profile_not_available)
    }
}
