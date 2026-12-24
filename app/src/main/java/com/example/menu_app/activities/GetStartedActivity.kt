package com.example.menu_app.activities

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.menu_app.R
import com.example.menu_app.utils.applySystemBarInsets
import com.example.menu_app.utils.enableBrandEdgeToEdge
import com.example.menu_app.utils.footerWithAction
import com.example.menu_app.auth.UserManager
import com.example.menu_app.databinding.ActivityGetStartedBinding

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

        enableBrandEdgeToEdge()
        binding = ActivityGetStartedBinding.inflate(layoutInflater)
        setContentView(binding.root)
        // Style Sign Up text
        binding.tvSignUp.text = footerWithAction("Don't have an account? Sign Up", "Sign Up")

        applySystemBarInsets(bottomId = R.id.bottomArea)

        binding.btnGetStarted.setOnClickListener { openLogin() }
        binding.tvSignUp.setOnClickListener {
            startActivity(Intent(this, ActivityRegister::class.java))
        }
    }

    private fun openLogin() {
        startActivity(Intent(this, AuthActivity::class.java))
    }
}
