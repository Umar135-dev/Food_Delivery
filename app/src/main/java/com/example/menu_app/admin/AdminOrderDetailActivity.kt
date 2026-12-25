package com.example.menu_app.admin

import android.content.Context
import android.content.Intent
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.activity.viewModels
import androidx.core.view.children
import androidx.core.view.isVisible
import com.example.menu_app.R
import com.example.menu_app.data.Address
import com.example.menu_app.data.AdminOrder
import com.example.menu_app.data.OrderStatus
import com.example.menu_app.databinding.ContentAdminOrderBinding
import com.example.menu_app.databinding.ItemAdminUpdateBinding
import com.example.menu_app.utils.Money
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** One order as it was saved. Only its status can be changed. */
class AdminOrderDetailActivity : AdminActivity() {

    private lateinit var binding: ContentAdminOrderBinding
    private val viewModel: AdminOrderDetailViewModel by viewModels()

    override val titleRes = R.string.admin_order_title

    override fun createContent(parent: ViewGroup): View {
        binding = ContentAdminOrderBinding.inflate(layoutInflater, parent, false)
        return binding.root
    }

    override fun onAccessGranted() {
        val uid = intent.getStringExtra(EXTRA_UID).orEmpty()
        val orderId = intent.getStringExtra(EXTRA_ORDER_ID).orEmpty()

        observe(viewModel)
        viewModel.state.observe(this) { state ->
            binding.state.show(state) { viewModel.load(uid, orderId) }
            binding.scroll.isVisible = state is LoadState.Ready
            (state as? LoadState.Ready)?.data?.let(::showOrder)
        }
        viewModel.saving.observe(this) { saving ->
            binding.statusButtons.children.forEach { it.isEnabled = !saving }
        }
        viewModel.load(uid, orderId)
    }

    private fun showOrder(order: AdminOrder) = with(binding) {
        tvNumber.text = getString(
            R.string.admin_order_number, order.displayOrderId.ifBlank { order.orderId.take(8) }
        )
        tvStatus.text = OrderStatus.label(order.status)
        tvDate.text = formatOrderTime(order.createdAt)

        showStatusButtons(order)

        val address = order.address?.let { Address.fromMap(it) }
        tvAddress.text = if (address == null) getString(R.string.admin_no_address) else {
            listOf(address.fullName, address.phone, address.summary())
                .filter { it.isNotBlank() }.joinToString("\n")
        }
        val notes = listOfNotNull(
            order.deliveryInstructions?.ifBlank { null }
                ?.let { getString(R.string.admin_instructions, it) },
            order.orderNotes?.ifBlank { null }?.let { getString(R.string.admin_order_notes, it) }
        )
        tvInstructions.isVisible = notes.isNotEmpty()
        tvInstructions.text = notes.joinToString("\n")

        orderLines.removeAllViews()
        order.lines.forEach { line ->
            val row = ItemAdminUpdateBinding.inflate(layoutInflater, orderLines, true)
            row.updateSubject.text = getString(R.string.admin_order_line, line.quantity, line.name)
            row.updateDetail.text = listOfNotNull(
                Money.format(line.lineTotalCents),
                line.note.ifBlank { null }?.let { getString(R.string.admin_line_note, it) }
            ).joinToString(" · ")
        }

        val totals = order.totals
        tvSubtotal.text = totals?.let { Money.format(it.subtotalCents) }.orEmpty()
        tvDelivery.text = totals?.let { Money.format(it.deliveryCents) }.orEmpty()
        tvTax.text = totals?.let { Money.format(it.taxCents) }.orEmpty()
        tvTotal.text = totals?.let { Money.format(it.totalCents) }.orEmpty()

        val history = order.statusHistory.orEmpty()
        cardHistory.isVisible = history.isNotEmpty()
        tvHistory.text = history.joinToString("\n") {
            getString(R.string.admin_history_step, OrderStatus.label(it.status), formatOrderTime(it.at))
        }
    }

    private fun showStatusButtons(order: AdminOrder) {
        val next = order.nextStatuses.orEmpty()
        binding.tvFinal.isVisible = next.isEmpty()
        binding.statusButtons.removeAllViews()

        next.forEach { status ->
            val cancels = status == OrderStatus.CANCELLED
            val look = if (cancels) ContextThemeWrapper(this, R.style.ThemeOverlay_MenuApp_DangerButton) else this
            val button = MaterialButton(look).apply {
                text = if (cancels) getString(R.string.admin_cancel_order)
                else getString(R.string.admin_mark_as, OrderStatus.label(status))
                isEnabled = viewModel.saving.value != true
                setOnClickListener { confirm(order, status) }
            }
            binding.statusButtons.addView(
                button,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = resources.getDimensionPixelSize(R.dimen.space_sm) }
            )
        }
    }

    private fun confirm(order: AdminOrder, status: String) {
        val cancels = status == OrderStatus.CANCELLED
        val label = OrderStatus.label(status)

        MaterialAlertDialogBuilder(this)
            .setTitle(if (cancels) R.string.admin_cancel_confirm_title else R.string.admin_status_confirm_title)
            .setMessage(
                if (cancels) getString(R.string.admin_cancel_confirm)
                else getString(R.string.admin_status_confirm, label)
            )
            .setNegativeButton(if (cancels) R.string.admin_keep_order else R.string.admin_cancel, null)
            .setPositiveButton(if (cancels) getString(R.string.admin_cancel_order) else label) { _, _ ->
                viewModel.setStatus(order, status)
            }
            .show()
    }

    companion object {
        private const val EXTRA_UID = "uid"
        private const val EXTRA_ORDER_ID = "order_id"

        fun intent(context: Context, uid: String, orderId: String): Intent =
            Intent(context, AdminOrderDetailActivity::class.java)
                .putExtra(EXTRA_UID, uid)
                .putExtra(EXTRA_ORDER_ID, orderId)
    }
}
