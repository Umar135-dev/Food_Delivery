package com.example.menu_app.utils

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.example.menu_app.R
import com.example.menu_app.data.OrderLine
import com.example.menu_app.data.OrderStatus
import com.example.menu_app.data.OrderTotals
import com.example.menu_app.databinding.ItemOrderLineBinding
import com.example.menu_app.databinding.ViewAdminStateBinding
import com.example.menu_app.databinding.ViewPriceSummaryBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Shared pieces of the customer screens. The state view has the same layout as in the admin area.

fun ViewAdminStateBinding.showLoading() {
    root.isVisible = true
    stateProgress.isVisible = true
    stateTitle.isVisible = false
    stateMessage.isVisible = false
    stateRetry.isVisible = false
}

/** An empty list or a failure, with the one action that helps. */
fun ViewAdminStateBinding.showMessage(
    @StringRes title: Int,
    message: CharSequence,
    @StringRes action: Int,
    onAction: () -> Unit
) {
    root.isVisible = true
    stateProgress.isVisible = false
    stateTitle.isVisible = true
    stateTitle.setText(title)
    stateMessage.isVisible = true
    stateMessage.text = message
    stateRetry.isVisible = true
    stateRetry.setText(action)
    stateRetry.setOnClickListener { onAction() }
}

fun ViewPriceSummaryBinding.show(totals: OrderTotals) {
    tvSubtotalValue.text = Money.format(totals.subtotalCents)
    tvDeliveryValue.text =
        if (totals.deliveryCents == 0L) root.context.getString(R.string.price_free)
        else Money.format(totals.deliveryCents)
    tvTaxValue.text = Money.format(totals.taxCents)
    tvTotalValue.text = Money.format(totals.totalCents)
}

/** Replaces the rows of this layout with one row per dish. */
fun LinearLayout.showOrderLines(lines: List<OrderLine>) {
    removeAllViews()
    lines.forEach { line ->
        val row = ItemOrderLineBinding.inflate(LayoutInflater.from(context), this, true)
        row.tvLineName.text = line.name.ifBlank { context.getString(R.string.orders_unnamed_item) }
        row.tvLineNote.isVisible = line.note.isNotBlank()
        row.tvLineNote.text = context.getString(R.string.orders_note, line.note)
        row.tvLineQuantity.text = context.getString(
            R.string.price_quantity, line.quantity, Money.format(line.unitPriceCents)
        )
        row.tvLineTotal.text = Money.format(line.lineTotalCents)
    }
}

/** Green for delivered, red for cancelled, gold while the order is in progress. */
fun TextView.showOrderStatus(status: String) {
    val (surface, textColor) = when (status) {
        OrderStatus.DELIVERED -> R.color.surface_success to R.color.status_success
        OrderStatus.CANCELLED -> R.color.surface_error to R.color.status_error
        else -> R.color.surface_highlight to R.color.text_accent
    }
    text = OrderStatus.label(status)
    setTextColor(ContextCompat.getColor(context, textColor))
    backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(context, surface))
}

/** With very large text, words no longer fit beside the picture, so [text] goes below it. */
fun LinearLayout.stackForLargeText(text: View) {
    if (resources.configuration.run { screenWidthDp / fontScale } >= 200) return
    orientation = LinearLayout.VERTICAL
    text.updateLayoutParams<LinearLayout.LayoutParams> {
        width = LinearLayout.LayoutParams.MATCH_PARENT
        weight = 0f
        marginStart = 0
        topMargin = resources.getDimensionPixelSize(R.dimen.space_md)
    }
}

/** Empty when the date was not saved. */
fun formatOrderDate(millis: Long): String =
    if (millis > 0) SimpleDateFormat("dd MMM yyyy, h:mm a", Locale.getDefault()).format(Date(millis))
    else ""
