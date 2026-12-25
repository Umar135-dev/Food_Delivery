package com.example.menu_app.admin

import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.viewModels
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.menu_app.R
import com.example.menu_app.data.AdminOrder
import com.example.menu_app.data.OrderStatus
import com.example.menu_app.databinding.ContentAdminOrdersBinding
import com.example.menu_app.databinding.ItemAdminOrderBinding
import com.example.menu_app.utils.Money
import java.text.DateFormat
import java.util.Date

class AdminOrdersActivity : AdminActivity() {

    private lateinit var binding: ContentAdminOrdersBinding
    private val viewModel: AdminOrdersViewModel by viewModels()

    override val titleRes = R.string.admin_orders_title

    override fun createContent(parent: ViewGroup): View {
        binding = ContentAdminOrdersBinding.inflate(layoutInflater, parent, false)
        return binding.root
    }

    override fun onAccessGranted() {
        val adapter = AdminOrderAdapter {
            startActivity(AdminOrderDetailActivity.intent(this, it.uid, it.orderId))
        }
        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = adapter
        binding.btnMore.setOnClickListener { viewModel.loadMore() }
        frame.btnRefresh.isVisible = true
        frame.btnRefresh.setOnClickListener { viewModel.reload() }

        if (viewModel.state.value is LoadState.Loading) {
            viewModel.show(intent.getStringExtra(EXTRA_STATUS))
        }
        binding.chipsStatus.showOptions(
            listOf<Pair<String?, String>>(null to getString(R.string.admin_filter_all)) +
                    OrderStatus.ALL.map { it to OrderStatus.label(it) },
            viewModel.status,
            viewModel::show
        )
        viewModel.search(binding.etSearch.text.toString())
        binding.etSearch.doAfterTextChanged { viewModel.search(it.toString()) }

        observe(viewModel)
        viewModel.state.observe(this) { state ->
            binding.state.show(state) { viewModel.reload() }

            val content = (state as? LoadState.Ready)?.data
            binding.btnMore.isVisible = content?.hasMore == true
            binding.list.showRows(adapter, content?.orders.orEmpty(), content?.view)
            if (content != null && content.orders.isEmpty()) {
                binding.state.showEmpty(
                    R.string.admin_orders_empty,
                    if (content.searching && content.hasMore) R.string.admin_orders_no_match
                    else if (content.searching) R.string.admin_menu_empty_message
                    else R.string.admin_orders_empty_message
                )
            }
        }
        viewModel.loadingMore.observe(this) { binding.btnMore.isEnabled = !it }
        viewModel.reload()
    }

    override fun onRestart() {
        super.onRestart()
        // Back from an order, whose status may have changed.
        if (hasAccess) viewModel.reload()
    }

    companion object {
        private const val EXTRA_STATUS = "status"

        fun intent(context: Context, status: String): Intent =
            Intent(context, AdminOrdersActivity::class.java).putExtra(EXTRA_STATUS, status)
    }
}

internal fun formatOrderTime(millis: Long?): String = if (millis == null) "" else
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))

private class AdminOrderAdapter(
    private val onOpen: (AdminOrder) -> Unit
) : ListAdapter<AdminOrder, AdminOrderAdapter.Holder>(Diff) {

    class Holder(val binding: ItemAdminOrderBinding) : RecyclerView.ViewHolder(binding.root)

    object Diff : DiffUtil.ItemCallback<AdminOrder>() {
        override fun areItemsTheSame(a: AdminOrder, b: AdminOrder) =
            a.uid == b.uid && a.orderId == b.orderId

        override fun areContentsTheSame(a: AdminOrder, b: AdminOrder) = a == b
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
        ItemAdminOrderBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: Holder, position: Int) = with(holder.binding) {
        val order = getItem(position)
        val context = root.context

        tvNumber.text = context.getString(
            R.string.admin_order_number, order.displayOrderId.ifBlank { order.orderId.take(8) }
        )
        tvStatus.text = OrderStatus.label(order.status)
        tvDate.text = formatOrderTime(order.createdAt)
        tvCustomer.text = order.customerName
        tvCount.text = context.getString(R.string.admin_order_line_count, order.itemCount)
        tvTotal.text = order.totals?.let { Money.format(it.totalCents) }.orEmpty()
        root.setOnClickListener { onOpen(order) }
    }
}
