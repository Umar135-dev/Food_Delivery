package com.example.menu_app.admin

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
import com.example.menu_app.data.MenuCategories
import com.example.menu_app.data.MenuItem
import com.example.menu_app.databinding.ContentAdminMenuBinding
import com.example.menu_app.databinding.ItemAdminMenuBinding
import com.example.menu_app.utils.Money
import com.example.menu_app.utils.loadMenuImage
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class AdminMenuActivity : AdminActivity() {

    private lateinit var binding: ContentAdminMenuBinding
    private val viewModel: AdminMenuViewModel by viewModels()

    override val titleRes = R.string.admin_menu_title

    override fun createContent(parent: ViewGroup): View {
        binding = ContentAdminMenuBinding.inflate(layoutInflater, parent, false)
        return binding.root
    }

    override fun onAccessGranted() {
        val adapter = AdminMenuAdapter(
            onEdit = { startActivity(AdminItemActivity.intent(this, it.id)) },
            onAvailable = viewModel::setAvailable,
            onArchive = ::confirmArchive,
            onRestore = viewModel::restore
        )
        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = adapter
        binding.btnAdd.setOnClickListener { startActivity(AdminItemActivity.intent(this)) }

        binding.chipsFilter.showOptions(
            MenuFilter.entries.map { it to getString(it.label) }, viewModel.filter, viewModel::show
        )
        viewModel.search(binding.etSearch.text.toString())
        binding.etSearch.doAfterTextChanged { viewModel.search(it.toString()) }

        observe(viewModel)
        viewModel.state.observe(this) { state ->
            binding.state.show(state) { viewModel.retry() }

            val content = (state as? LoadState.Ready)?.data ?: return@observe
            binding.list.showRows(adapter, content.rows, content.view)
            if (content.rows.isEmpty()) {
                binding.state.showEmpty(
                    R.string.admin_menu_empty_title, R.string.admin_menu_empty_message
                )
            }
            binding.chipsCategory.showOptions(
                listOf(MenuCategories.ALL to getString(R.string.admin_all_categories)) +
                        content.categories.map { it to it },
                viewModel.category,
                viewModel::showCategory
            )
        }
        viewModel.listenToMenu()
    }

    private fun confirmArchive(item: MenuItem) {
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.admin_archive_title, item.name))
            .setMessage(R.string.admin_archive_message)
            .setNegativeButton(R.string.admin_cancel, null)
            .setPositiveButton(R.string.admin_archive) { _, _ -> viewModel.archive(item) }
            .show()
    }
}

private class AdminMenuAdapter(
    private val onEdit: (MenuItem) -> Unit,
    private val onAvailable: (MenuItem, Boolean) -> Unit,
    private val onArchive: (MenuItem) -> Unit,
    private val onRestore: (MenuItem) -> Unit
) : ListAdapter<AdminMenuRow, AdminMenuAdapter.Holder>(Diff) {

    class Holder(val binding: ItemAdminMenuBinding) : RecyclerView.ViewHolder(binding.root)

    object Diff : DiffUtil.ItemCallback<AdminMenuRow>() {
        override fun areItemsTheSame(a: AdminMenuRow, b: AdminMenuRow) = a.item.id == b.item.id
        override fun areContentsTheSame(a: AdminMenuRow, b: AdminMenuRow) = a == b
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
        ItemAdminMenuBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: Holder, position: Int) = with(holder.binding) {
        val (item, saving) = getItem(position)
        val context = root.context

        ivItem.loadMenuImage(item.id, item.imageUrl)
        tvName.text = item.name.ifBlank { item.id }
        tvCategory.text = item.category
        tvPrice.text =
            if (item.price > 0) Money.formatRupees(item.price) else context.getString(R.string.admin_no_price)

        swAvailable.isVisible = !item.archived
        swAvailable.isEnabled = !saving
        swAvailable.isChecked = item.available
        swAvailable.contentDescription = context.getString(R.string.admin_availability_of, item.name)
        // A click listener, not a checked listener: binding a row must never send a change.
        swAvailable.setOnClickListener { onAvailable(item, swAvailable.isChecked) }

        btnEdit.isVisible = !item.archived
        btnEdit.isEnabled = !saving
        btnEdit.setOnClickListener { onEdit(item) }

        btnArchive.isEnabled = !saving
        btnArchive.setText(if (item.archived) R.string.admin_restore else R.string.admin_archive)
        btnArchive.setOnClickListener { if (item.archived) onRestore(item) else onArchive(item) }
    }
}
