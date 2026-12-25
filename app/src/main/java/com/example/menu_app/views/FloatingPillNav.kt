package com.example.menu_app.views

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Parcelable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.IdRes
import androidx.annotation.MenuRes
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import com.example.menu_app.R


class FloatingPillNav @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private class Entry(
        val item: MenuItem,
        val root: LinearLayout,
        val circle: FrameLayout,
        val icon: ImageView,
        val label: TextView,
        val badge: TextView
    )

    private val entries = ArrayList<Entry>()
    private var selectedId = View.NO_ID
    private var onSelected: ((MenuItem) -> Boolean)? = null

    private val colorCircle = ContextCompat.getColor(context, R.color.pill_nav_active_circle)
    private val colorActiveIcon = ContextCompat.getColor(context, R.color.pill_nav_active_icon)
    private val colorActiveLabel = ContextCompat.getColor(context, R.color.pill_nav_active_label)
    private val colorInactive = ContextCompat.getColor(context, R.color.pill_nav_inactive)
    private val colorBadgeBg = ContextCompat.getColor(context, R.color.pill_nav_badge_bg)
    private val colorBadgeText = ContextCompat.getColor(context, R.color.pill_nav_badge_text)
    fun setOnItemSelectedListener(listener: ((MenuItem) -> Boolean)?) {
        onSelected = listener
    }
    var selectedItemId: Int
        get() = selectedId
        set(value) {
            if (entries.any { it.item.itemId == value }) applySelection(value)
        }


    fun setBadgeCount(@IdRes itemId: Int, count: Int) {
        val entry = entries.firstOrNull { it.item.itemId == itemId } ?: return
        if (count > 0) {
            entry.badge.text = if (count > 99) "99+" else count.toString()
            entry.badge.visibility = View.VISIBLE
        } else {
            entry.badge.visibility = View.GONE
        }
    }

    // ---------------------------------------------------------------- building

    private fun inflateMenu(@MenuRes menuRes: Int) {
        val popup = PopupMenu(context, this)
        popup.menuInflater.inflate(menuRes, popup.menu)
        val menu = popup.menu
        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            if (item.isVisible) addEntry(item)
        }
        entries.firstOrNull()?.let { applySelection(it.item.itemId) }
    }

    private fun addEntry(item: MenuItem) {
        val icon = ImageView(context).apply {
            setImageDrawable(item.icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        // The round highlight sits on this view.
        val circle = FrameLayout(context).apply {
            addView(icon, FrameLayout.LayoutParams(dp(ICON_DP), dp(ICON_DP), Gravity.CENTER))
        }

        val badge = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTextColor(colorBadgeText)
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            includeFontPadding = false
            minWidth = dp(16)
            minHeight = dp(16)
            setPadding(dp(4), 0, dp(4), 0)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(8).toFloat()
                setColor(colorBadgeBg)
            }
            visibility = View.GONE
        }

        val iconFrame = FrameLayout(context).apply {
            clipChildren = false
            addView(circle, FrameLayout.LayoutParams(dp(CIRCLE_DP), dp(CIRCLE_DP), Gravity.CENTER))
            addView(
                badge,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.START
                ).apply { marginStart = dp(48) } // beside the icon, however large the count is
            )
        }

        val label = TextView(context).apply {
            text = item.title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, LABEL_SP)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
        }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            clipChildren = false
            minimumHeight = dp(56)
            isClickable = true
            isFocusable = true
            contentDescription = item.title
            // No background and no ripple on purpose: a tap must not flash any colour.
            // Only the selected item's circle, icon and label change colour.
            background = null
            addView(
                iconFrame,
                LinearLayout.LayoutParams(dp(84), dp(CIRCLE_DP))
            )
            addView(
                label,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(1) }
            )
            setOnClickListener { handleClick(item) }
        }

        addView(
            root,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(2), dp(6), dp(2), dp(6))
            }
        )
        entries.add(Entry(item, root, circle, icon, label, badge))
    }

    // ---------------------------------------------------------------- selection

    private fun handleClick(item: MenuItem) {
        if (item.itemId == selectedId) return
        val accepted = onSelected?.invoke(item) ?: true
        if (accepted) applySelection(item.itemId)
    }

    private fun applySelection(id: Int) {
        selectedId = id
        for (e in entries) {
            val selected = e.item.itemId == id
            e.root.isSelected = selected
            e.circle.background = if (selected) circleBackground() else null
            ImageViewCompat.setImageTintList(
                e.icon,
                ColorStateList.valueOf(if (selected) colorActiveIcon else colorInactive)
            )
            e.label.setTextColor(if (selected) colorActiveLabel else colorInactive)
            e.label.setTypeface(Typeface.DEFAULT, if (selected) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun circleBackground() = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(colorCircle)
    }

    // ---------------------------------------------------------------- state

    override fun onSaveInstanceState(): Parcelable? {
        return Bundle().apply {
            putParcelable(STATE_SUPER, super.onSaveInstanceState())
            putInt(STATE_SELECTED, selectedId)
        }
    }

    @Suppress("DEPRECATION")
    override fun onRestoreInstanceState(state: Parcelable?) {
        if (state is Bundle) {
            super.onRestoreInstanceState(state.getParcelable<Parcelable>(STATE_SUPER))
            val id = state.getInt(STATE_SELECTED, View.NO_ID)
            if (entries.any { it.item.itemId == id }) applySelection(id)
        } else {
            super.onRestoreInstanceState(state)
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    private companion object {
        const val ICON_DP = 22
        const val CIRCLE_DP = 36
        const val LABEL_SP = 11f
        const val STATE_SUPER = "state_super"
        const val STATE_SELECTED = "state_selected"
    }

    // Keep this block LAST: it uses the properties declared above.
    init {
        orientation = HORIZONTAL
        clipChildren = false
        setPadding(dp(6), 0, dp(6), 0)

        var menuRes = 0
        val ta = context.obtainStyledAttributes(attrs, R.styleable.FloatingPillNav)
        try {
            menuRes = ta.getResourceId(R.styleable.FloatingPillNav_pillMenu, 0)
        } finally {
            ta.recycle()
        }
        if (menuRes != 0) inflateMenu(menuRes)
    }
}