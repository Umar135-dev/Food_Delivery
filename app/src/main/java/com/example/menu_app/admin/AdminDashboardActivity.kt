package com.example.menu_app.admin

import android.content.Intent
import android.text.format.DateUtils
import android.view.View
import android.view.ViewGroup
import androidx.activity.viewModels
import androidx.core.view.isVisible
import com.example.menu_app.R
import com.example.menu_app.auth.UserManager
import com.example.menu_app.data.AdminAuditRecord
import com.example.menu_app.data.OrderStatus
import com.example.menu_app.databinding.ContentAdminDashboardBinding
import com.example.menu_app.databinding.ItemAdminUpdateBinding
import com.example.menu_app.databinding.ViewAdminActionBinding
import com.example.menu_app.databinding.ViewAdminStatBinding
import com.example.menu_app.utils.showLogoutDialog

class AdminDashboardActivity : AdminActivity() {

    private lateinit var binding: ContentAdminDashboardBinding
    private val viewModel: AdminDashboardViewModel by viewModels()

    override val titleRes = R.string.admin_dashboard_title

    override fun createContent(parent: ViewGroup): View {
        binding = ContentAdminDashboardBinding.inflate(layoutInflater, parent, false)
        return binding.root
    }

    override fun onAccessGranted() {
        frame.btnRefresh.isVisible = true
        frame.btnRefresh.setOnClickListener { viewModel.refresh() }
        frame.btnLogout.isVisible = true
        frame.btnLogout.setOnClickListener { showLogoutDialog { logout() } }

        binding.tvSignedIn.text =
            getString(R.string.admin_signed_in_as, UserManager.currentUser?.email.orEmpty())

        binding.actionMenu.set(R.drawable.ic_nav_food, R.string.admin_menu_title, R.string.admin_menu_hint) {
            open(AdminMenuActivity::class.java)
        }
        binding.actionCategories.set(R.drawable.ic_category, R.string.admin_categories, R.string.admin_categories_hint) {
            open(AdminCategoriesActivity::class.java)
        }
        binding.actionOrders.set(R.drawable.ic_orders, R.string.admin_orders_title, R.string.admin_orders_hint) {
            open(AdminOrdersActivity::class.java)
        }
        binding.cardNewOrders.setOnClickListener {
            startActivity(AdminOrdersActivity.intent(this, OrderStatus.PLACED))
        }

        observe(viewModel)
        viewModel.stats.observe(this) { state ->
            val stats = (state as? LoadState.Ready)?.data
            binding.statTotal.set(stats?.total, R.string.admin_total_items)
            binding.statAvailable.set(stats?.available, R.string.admin_available)
            binding.statUnavailable.set(stats?.unavailable, R.string.admin_unavailable)
        }
        viewModel.categories.observe(this) { state ->
            binding.statCategories.set((state as? LoadState.Ready)?.data, R.string.admin_categories)
        }
        viewModel.newOrders.observe(this, ::showNewOrders)
        viewModel.updates.observe(this, ::showUpdates)
        viewModel.refresh()
    }

    override fun onRestart() {
        super.onRestart()
        // Back from another admin screen, where something may have changed.
        if (hasAccess) viewModel.refresh()
    }

    private fun open(screen: Class<*>) = startActivity(Intent(this, screen))

    private fun showNewOrders(state: LoadState<AdminDashboardViewModel.NewOrders>) {
        val orders = (state as? LoadState.Ready)?.data

        binding.tvNewOrders.text = when {
            orders == null -> getString(R.string.admin_no_value)
            orders.hasMore -> getString(R.string.admin_count_more, orders.count)
            else -> orders.count.toString()
        }
        binding.tvNewOrdersHint.text =
            (state as? LoadState.Failed)?.message ?: getString(R.string.admin_new_orders_hint)
    }

    private fun showUpdates(state: LoadState<List<AdminDashboardViewModel.Update>>) {
        val updates = (state as? LoadState.Ready)?.data.orEmpty()

        binding.progressUpdates.isVisible = state is LoadState.Loading
        binding.tvUpdatesMessage.isVisible = state !is LoadState.Loading && updates.isEmpty()
        binding.tvUpdatesMessage.text =
            (state as? LoadState.Failed)?.message ?: getString(R.string.admin_no_updates)

        binding.listUpdates.removeAllViews()
        updates.forEach { update ->
            val row = ItemAdminUpdateBinding.inflate(layoutInflater, binding.listUpdates, true)
            row.updateSubject.text = update.subject
            row.updateDetail.text = listOfNotNull(
                describe(update.record),
                update.record.createdAt?.let {
                    DateUtils.getRelativeTimeSpanString(
                        it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
                    )
                }
            ).joinToString(" · ")
        }
    }

    private fun describe(record: AdminAuditRecord): String =
        when (record.action.substringAfter('.')) {
            "create" -> getString(R.string.admin_update_create)
            "archive" -> getString(R.string.admin_update_archive)
            "restore" -> getString(R.string.admin_update_restore)
            "delete" -> getString(R.string.admin_update_delete)
            else -> getString(
                R.string.admin_update_changed,
                record.changes.orEmpty().keys.mapNotNull(FIELD_NAMES::get)
                    .joinToString { getString(it).lowercase() }
            )
        }

    private fun ViewAdminStatBinding.set(value: Int?, label: Int) {
        statValue.text = value?.toString() ?: getString(R.string.admin_no_value)
        statLabel.setText(label)
    }

    private fun ViewAdminActionBinding.set(icon: Int, title: Int, hint: Int, onClick: () -> Unit) {
        actionIcon.setImageResource(icon)
        actionTitle.setText(title)
        actionHint.setText(hint)
        root.setOnClickListener { onClick() }
    }

    private companion object {
        /** Names for the changed fields in the server's audit records. */
        val FIELD_NAMES = mapOf(
            "name" to R.string.admin_name,
            "subtitle" to R.string.admin_field_subtitle,
            "description" to R.string.admin_field_description,
            "price" to R.string.admin_field_price,
            "category" to R.string.admin_category,
            "imageUrl" to R.string.admin_photo,
            "available" to R.string.admin_field_availability,
            "active" to R.string.admin_field_availability,
            "maxQuantity" to R.string.admin_field_quantity
        )
    }
}
