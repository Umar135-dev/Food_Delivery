package com.example.menu_app.activities

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.doOnLayout
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import com.example.menu_app.R
import com.example.menu_app.admin.AdminDashboardActivity
import com.example.menu_app.auth.UserManager
import com.example.menu_app.data.CartManager
import com.example.menu_app.databinding.ActivityMainBinding
import com.example.menu_app.fragments.About
import com.example.menu_app.fragments.FoodFragment
import com.example.menu_app.fragments.Drinks
import com.example.menu_app.utils.enableBrandEdgeToEdge
import com.example.menu_app.utils.confirmLogout

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var showAdminEntry = false

    override fun onResume() {
        super.onResume()
        updateCartBadge()
        checkAdminRole()
    }

    /**
     * Only decides whether the menu shows "Admin Panel". The claim is inside the token issued by
     * Firebase; the admin screens and the server check it again.
     */
    private fun checkAdminRole() {
        showAdminEntry = false
        val user = UserManager.currentUser ?: return

        user.getIdToken(false).addOnSuccessListener { token ->
            showAdminEntry = token.claims["admin"] == true && user.isEmailVerified &&
                    user.uid == UserManager.currentUser?.uid
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        CartManager.init(applicationContext)
        super.onCreate(savedInstanceState)
        enableBrandEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Bottom padding the layout reserves for the floating nav (read from activity_main.xml)
        val navReservedPadding = binding.fragmentContainer.paddingBottom
        val navMargin =
            (binding.bottomNavigation.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin
        // Large font sizes make the nav taller, so the page has to leave more room for it.
        var navGrowth = 0
        binding.bottomNavigation.doOnLayout {
            navGrowth = it.height - it.minimumHeight
            if (navGrowth > 0) ViewCompat.requestApplyInsets(binding.main)
        }
        val keyboardPadding = (16 * resources.displayMetrics.density).toInt()

        // Apply system bars AND the keyboard (IME) so the list can scroll to its last item
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val keyboardOpen = insets.isVisible(WindowInsetsCompat.Type.ime())

            // Lift the whole screen above the keyboard. Otherwise the page continues behind the
            // system navigation bar and only the floating nav moves up.
            v.setPadding(bars.left, bars.top, bars.right, if (keyboardOpen) ime.bottom else 0)
            binding.bottomNavigation.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = navMargin + bars.bottom
            }

            // Hide the floating nav while typing and give its reserved space back
            binding.bottomNavigation.visibility = if (keyboardOpen) View.GONE else View.VISIBLE
            binding.fragmentContainer.updatePadding(
                bottom = if (keyboardOpen) keyboardPadding else navReservedPadding + navGrowth + bars.bottom
            )
            insets
        }

        // Header buttons
        binding.navCart.setOnClickListener {
            startActivity(Intent(this, CartActivity::class.java))
        }
        binding.ivProfile.setOnClickListener { showProfileMenu(it) }

        if (savedInstanceState == null) {
            replaceFragment(FoodFragment())
        }

        binding.bottomNavigation.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_food -> { // The whole menu; drinks also have their own tab.
                    replaceFragment(FoodFragment())
                    true
                }
                R.id.nav_drinks -> {
                    replaceFragment(Drinks())
                    true
                }
                R.id.navCart -> {
                    startActivity(Intent(this, CartActivity::class.java))
                    false
                }
                R.id.nav_about -> {
                    replaceFragment(About())
                    true
                }
                else -> false
            }
        }

        updateCartBadge()
    }

    private fun showProfileMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menuInflater.inflate(R.menu.profile_menu, popup.menu)
        popup.menu.findItem(R.id.menu_admin).isVisible = showAdminEntry
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.menu_profile -> {
                    startActivity(Intent(this, ProfileActivity::class.java))
                    true
                }
                R.id.menu_orders -> {
                    startActivity(Intent(this, OrderHistoryActivity::class.java))
                    true
                }
                R.id.menu_admin -> {
                    startActivity(Intent(this, AdminDashboardActivity::class.java))
                    true
                }
                R.id.menu_logout -> {
                    confirmLogout()
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    /** Each tab names itself in the shared header. */
    fun showHeader(title: CharSequence, subtitle: CharSequence) {
        binding.textViewTitle.text = title
        binding.textViewSubtitle.text = subtitle
    }

    // Updates the count on the top cart button and the bottom nav badge
    fun updateCartBadge() {
        val totalCount = CartManager.totalQuantity()

        if (totalCount > 0) {
            binding.tvCartBadge.visibility = View.VISIBLE
            binding.tvCartBadge.text = if (totalCount > 99) "99+" else totalCount.toString()
        } else {
            binding.tvCartBadge.visibility = View.GONE
        }

        binding.bottomNavigation.setBadgeCount(R.id.navCart, totalCount)
    }

    private fun replaceFragment(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragment_container, fragment)
            .commit()
    }
}
