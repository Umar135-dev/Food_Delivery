package com.example.menu_app.fragments

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.example.menu_app.R
import com.example.menu_app.activities.AuthActivity
import com.example.menu_app.activities.OrderHistoryActivity
import com.example.menu_app.auth.UserManager
import com.example.menu_app.databinding.FragmentAboutBinding
import com.google.android.material.button.MaterialButton

class About : Fragment() {

    private var _binding: FragmentAboutBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {

        _binding = FragmentAboutBinding.inflate(
            inflater,
            container,
            false
        )

        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        // Load the signed-in user's information.
        loadUserInformation()

        // Open order history.
        binding.btnOrderHistory.setOnClickListener {

            startActivity(
                Intent(
                    requireContext(),
                    OrderHistoryActivity::class.java
                )
            )
        }

        // Logout confirmation.
        binding.btnLogout.setOnClickListener {
            showLogoutDialog()
        }

        // Set legal information.
        binding.txtPrivacyPolicy.text =
            getString(R.string.about_legal)
    }

    // ------------------------------------------------------------
    // User information
    // ------------------------------------------------------------

    private fun loadUserInformation() {

        val user = UserManager.currentUser

        val email = user?.email.orEmpty()

        // Prefer the actual Firebase display name.
        // Use the email prefix if no display name is available.
        val displayName = user?.displayName
            ?.takeIf { it.isNotBlank() }
            ?: email.substringBefore("@")
                .takeIf { it.isNotBlank() }
                ?.replaceFirstChar { it.uppercase() }
            ?: "Menu_App Member"

        binding.tvProfileName.text = displayName

        binding.tvProfileEmail.text = email.ifBlank {
            "Welcome to Menu_App"
        }

        // Display the first letter of the user's name.
        binding.tvAvatarLetter.text =
            displayName.firstOrNull()
                ?.uppercaseChar()
                ?.toString()
                ?: "M"
    }

    // ------------------------------------------------------------
    // Logout confirmation dialog
    // ------------------------------------------------------------

    private fun showLogoutDialog() {

        val dialogView = LayoutInflater.from(requireContext())
            .inflate(R.layout.dialog_logout, null)

        val dialog = AlertDialog.Builder(requireContext())
            .setView(dialogView)
            .create()

        dialog.window?.setBackgroundDrawableResource(
            android.R.color.transparent
        )

        val btnCancel = dialogView.findViewById<MaterialButton>(
            R.id.btnCancelLogout
        )

        val btnConfirm = dialogView.findViewById<MaterialButton>(
            R.id.btnConfirmLogout
        )

        // Cancel logout.
        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        // Confirm logout.
        btnConfirm.setOnClickListener {

            dialog.dismiss()

            UserManager.logout()

            val intent = Intent(
                requireContext(),
                AuthActivity::class.java
            ).apply {

                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TASK
            }

            startActivity(intent)
        }

        dialog.show()

        dialog.window?.setBackgroundDrawableResource(
            android.R.color.transparent
        )

        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.90).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    // ------------------------------------------------------------
    // Fragment cleanup
    // ------------------------------------------------------------

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
