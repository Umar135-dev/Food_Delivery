package com.example.menu_app.activities

import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.menu_app.R
import com.example.menu_app.auth.UserManager
import com.example.menu_app.databinding.ActivityGetStartedBinding
import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.widget.TextView

class GetStartedActivity : AppCompatActivity() {

    private lateinit var binding: ActivityGetStartedBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Already signed in? Skip straight to the app.
        if (UserManager.isUserLoggedIn()) {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }

        enableEdgeToEdge()
        binding = ActivityGetStartedBinding.inflate(layoutInflater)
        setContentView(binding.root)
        // Style Sign Up text
        val signUpText = findViewById<TextView>(R.id.tvSignUp)

        val footerText = "Don't have an account? Sign Up"
        val spannable = SpannableString(footerText)

        val start = footerText.indexOf("Sign Up")
        val end = start + "Sign Up".length

// Default footer color
        spannable.setSpan(
            ForegroundColorSpan(Color.parseColor("#555555")),
            0,
            footerText.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )

// Highlight Sign Up in gold-brown
        spannable.setSpan(
            ForegroundColorSpan(Color.parseColor("#A66F00")),
            start,
            end,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )

        signUpText.setText(
            spannable,
            TextView.BufferType.SPANNABLE
        )

        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        binding.btnGetStarted.setOnClickListener { openLogin() }
        binding.tvSignUp.setOnClickListener {
            startActivity(Intent(this, ActivityRegister::class.java))
        }
    }

    private fun openLogin() {
        startActivity(Intent(this, AuthActivity::class.java))
    }
}