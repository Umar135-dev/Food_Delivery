package com.example.menu_app.views

import android.content.Context
import android.util.AttributeSet
import androidx.core.content.ContextCompat
import androidx.core.content.withStyledAttributes
import com.example.menu_app.R
import com.google.android.material.bottomnavigation.BottomNavigationView

class FloatingPillNav @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = com.google.android.material.R.attr.bottomNavigationStyle
) : BottomNavigationView(context, attrs, defStyleAttr) {

    init {
        if (attrs != null) {
            context.withStyledAttributes(attrs, R.styleable.FloatingPillNav) {
                val menuRes = getResourceId(R.styleable.FloatingPillNav_pillMenu, 0)
                if (menuRes != 0) {
                    inflateMenu(menuRes)
                }
            }
        }
    }

    fun setBadgeCount(itemId: Int, count: Int) {
        if (count > 0) {
            val badge = getOrCreateBadge(itemId)
            badge.number = count
            badge.isVisible = true
            badge.backgroundColor = ContextCompat.getColor(context, R.color.gold)
            badge.badgeTextColor = ContextCompat.getColor(context, R.color.on_gold)
        } else {
            removeBadge(itemId)
        }
    }
}
