package com.example.menu_app.utils

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.ScrollView
import android.view.ViewGroup
import android.view.LayoutInflater
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import com.example.menu_app.R
import com.example.menu_app.activities.AuthActivity
import com.example.menu_app.activities.MainActivity
import com.example.menu_app.auth.UserManager

/** Edge-to-edge with dark system bar icons: every screen is light, also when the phone is in dark mode. */
fun ComponentActivity.enableBrandEdgeToEdge() {
    enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, LIGHT_BAR_SCRIM),
        navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, LIGHT_BAR_SCRIM)
    )
}

/**
 * Keeps content clear of the system bars and the keyboard. Pass [bottomId] when the bottom of the
 * screen has its own background, so that background continues behind the navigation bar.
 * With [hideBottomWhenCramped] that bar makes room for the form while the keyboard is open, if a
 * large display size leaves too little space for both.
 */
fun ComponentActivity.applySystemBarInsets(
    rootId: Int = R.id.main,
    bottomId: Int = rootId,
    hideBottomWhenCramped: Boolean = false
) {
    val root = findViewById<View>(rootId) ?: return
    val bottomView = findViewById<View>(bottomId) ?: root
    val bottomPadding = bottomView.paddingBottom
    var hiddenForKeyboard = false

    ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())

        if (bottomView === root) {
            v.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard.bottom))
        } else {
            val keyboardOpen = keyboard.bottom > bars.bottom
            v.setPadding(bars.left, bars.top, bars.right, if (keyboardOpen) keyboard.bottom else 0)
            if (hideBottomWhenCramped) {
                val cramped = v.height - keyboard.bottom < CRAMPED_DP * v.resources.displayMetrics.density
                if (keyboardOpen && cramped && bottomView.isVisible) {
                    bottomView.isVisible = false
                    hiddenForKeyboard = true
                } else if (!keyboardOpen && hiddenForKeyboard) {
                    bottomView.isVisible = true
                    hiddenForKeyboard = false
                }
            }
            bottomView.updatePadding(
                bottom = bottomPadding + if (keyboardOpen) 0 else bars.bottom
            )
        }
        if (keyboard.bottom > bars.bottom) v.keepFocusedFieldVisible()
        insets
    }
}

/** Scrolls the field being typed in above the keyboard, once the new padding has been laid out. */
fun View.keepFocusedFieldVisible() {
    post {
        // A ScrollView does not count its own bottom padding as covered, so it is added here.
        val covered = if (this is ScrollView) paddingBottom else 0
        findFocus()?.let { it.requestRectangleOnScreen(Rect(0, 0, it.width, it.height + covered)) }
    }
}

/** "Already have an account? Log in" style footers, with the action in the accent colour. */
fun Context.footerWithAction(text: String, action: String): CharSequence =
    SpannableString(text).apply {
        val start = text.indexOf(action)
        setSpan(
            ForegroundColorSpan(ContextCompat.getColor(this@footerWithAction, R.color.text_accent)),
            start,
            start + action.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
    }

/** The one logout confirmation used across the app. */
fun Context.showLogoutDialog(onConfirm: () -> Unit) {
    val view = LayoutInflater.from(this).inflate(R.layout.dialog_logout, null)
    val dialog = AlertDialog.Builder(this).setView(view).create()

    view.findViewById<View>(R.id.btnCancelLogout).setOnClickListener { dialog.dismiss() }
    view.findViewById<View>(R.id.btnConfirmLogout).setOnClickListener {
        dialog.dismiss()
        onConfirm()
    }

    dialog.show()
    dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
    dialog.window?.setLayout(
        (resources.displayMetrics.widthPixels * 0.90).toInt(),
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
}

/** Returns to the open Home screen, closing the screens above it. */
fun Activity.openHome() {
    startActivity(
        Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    )
    finish()
}

/** Asks for confirmation, signs out and opens Login with every other screen closed. */
fun Activity.confirmLogout() = showLogoutDialog {
    UserManager.logout()
    startActivity(
        Intent(this, AuthActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    )
    finish()
}

private const val CRAMPED_DP = 440
private val LIGHT_BAR_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
