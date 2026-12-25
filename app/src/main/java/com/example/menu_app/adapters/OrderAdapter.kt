package com.example.menu_app.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.menu_app.R
import com.example.menu_app.data.OrderSummary
import com.example.menu_app.utils.Money
import com.example.menu_app.utils.formatOrderDate
import com.example.menu_app.utils.showOrderStatus

/** Shows item_order.xml rows for the order history screen. */
class OrderAdapter(
    private val onView: (OrderSummary) -> Unit,
    private val onReorder: (OrderSummary) -> Unit
) : ListAdapter<OrderSummary, OrderAdapter.Holder>(Diff) {

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val tvOrderId: TextView = view.findViewById(R.id.tvOrderId)
        val tvStatus: TextView = view.findViewById(R.id.tvOrderStatus)
        val tvDate: TextView = view.findViewById(R.id.tvOrderDate)
        val tvItems: TextView = view.findViewById(R.id.tvOrderItems)
        val tvTotal: TextView = view.findViewById(R.id.tvOrderTotal)
        val btnView: Button = view.findViewById(R.id.btnViewOrder)
        val btnReorder: Button = view.findViewById(R.id.btnReorder)
    }

    object Diff : DiffUtil.ItemCallback<OrderSummary>() {
        override fun areItemsTheSame(a: OrderSummary, b: OrderSummary) = a.orderId == b.orderId
        override fun areContentsTheSame(a: OrderSummary, b: OrderSummary) = a == b
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_order, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val order = getItem(position)
        val context = holder.itemView.context
        holder.tvOrderId.text = context.getString(R.string.orders_number, order.displayNumber)
        holder.tvStatus.showOrderStatus(order.status)
        holder.tvDate.text = formatOrderDate(order.createdAtMillis)
        holder.tvItems.text = order.items.joinToString(", ") {
            "${it.quantity} x ${it.name.ifBlank { context.getString(R.string.orders_unnamed_item) }}"
        }
        holder.tvTotal.text = order.totals?.let { Money.format(it.totalCents) }
            ?: context.getString(R.string.price_not_saved)
        holder.btnReorder.isEnabled = order.items.isNotEmpty()
        holder.btnView.setOnClickListener { onView(order) }
        holder.btnReorder.setOnClickListener { onReorder(order) }
    }
}
