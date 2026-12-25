package com.example.menu_app.admin

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.menu_app.R
import com.example.menu_app.data.AdminCategory
import com.example.menu_app.databinding.ContentAdminCategoriesBinding
import com.example.menu_app.databinding.DialogAdminCategoryBinding
import com.example.menu_app.databinding.ItemAdminCategoryBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class AdminCategoriesActivity : AdminActivity() {

    private lateinit var binding: ContentAdminCategoriesBinding
    private val viewModel: AdminCategoriesViewModel by viewModels()

    override val titleRes = R.string.admin_categories

    override fun createContent(parent: ViewGroup): View {
        binding = ContentAdminCategoriesBinding.inflate(layoutInflater, parent, false)
        return binding.root
    }

    override fun onAccessGranted() {
        val adapter = AdminCategoryAdapter(
            onRename = { category ->
                askForName(R.string.admin_rename_category, category.name) {
                    if (it != category.name) viewModel.rename(category, it)
                }
            },
            onActive = viewModel::setActive,
            onDelete = ::confirmDelete
        )
        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = adapter
        binding.btnAdd.setOnClickListener {
            askForName(R.string.admin_add_category, "", viewModel::create)
        }

        observe(viewModel)
        viewModel.state.observe(this) { state ->
            binding.state.show(state) { viewModel.load() }

            val categories = (state as? LoadState.Ready)?.data ?: return@observe
            adapter.submitList(categories)
            // After a refused change the list is the same, but the switch the user moved is not.
            adapter.notifyItemRangeChanged(0, adapter.itemCount)
            if (categories.isEmpty()) {
                binding.state.showEmpty(
                    R.string.admin_categories_empty, R.string.admin_categories_empty_message
                )
            }
        }
        viewModel.saving.observe(this) { saving ->
            binding.btnAdd.isEnabled = !saving
            adapter.enabled = !saving
        }
        viewModel.load()
    }

    private fun askForName(title: Int, current: String, onName: (String) -> Unit) {
        val form = DialogAdminCategoryBinding.inflate(layoutInflater)
        form.etName.setText(current)

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setView(form.root)
            .setNegativeButton(R.string.admin_cancel, null)
            .setPositiveButton(R.string.admin_save, null)
            .show()

        // Set here so that an empty name keeps the dialog open.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = form.etName.text.toString().trim()
            if (name.isEmpty()) {
                form.tilName.error = getString(R.string.admin_error_category_name)
            } else {
                dialog.dismiss()
                onName(name)
            }
        }
    }

    private fun confirmDelete(category: AdminCategory) {
        val dialog = MaterialAlertDialogBuilder(this)

        if (category.isEmpty) {
            dialog.setTitle(getString(R.string.admin_delete_category_title, category.name))
                .setMessage(R.string.admin_delete_category_message)
                .setNegativeButton(R.string.admin_cancel, null)
                .setPositiveButton(R.string.admin_delete) { _, _ -> viewModel.delete(category) }
        } else {
            dialog.setTitle(getString(R.string.admin_category_in_use_title, category.name))
                .setMessage(
                    getString(
                        R.string.admin_category_in_use_message,
                        category.itemCount + category.archivedItemCount
                    )
                )
                .setPositiveButton(R.string.admin_ok, null)
        }
        dialog.show()
    }
}

private class AdminCategoryAdapter(
    private val onRename: (AdminCategory) -> Unit,
    private val onActive: (AdminCategory, Boolean) -> Unit,
    private val onDelete: (AdminCategory) -> Unit
) : ListAdapter<AdminCategory, AdminCategoryAdapter.Holder>(Diff) {

    /** Off while a change is being saved. */
    var enabled = true
        set(value) {
            if (field == value) return
            field = value
            notifyItemRangeChanged(0, itemCount)
        }

    class Holder(val binding: ItemAdminCategoryBinding) : RecyclerView.ViewHolder(binding.root)

    object Diff : DiffUtil.ItemCallback<AdminCategory>() {
        override fun areItemsTheSame(a: AdminCategory, b: AdminCategory) = a.name == b.name
        override fun areContentsTheSame(a: AdminCategory, b: AdminCategory) = a == b
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
        ItemAdminCategoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: Holder, position: Int) = with(holder.binding) {
        val category = getItem(position)
        val context = root.context

        tvName.text = category.name
        tvItems.text = if (category.archivedItemCount == 0) {
            context.getString(R.string.admin_category_items, category.itemCount)
        } else {
            context.getString(
                R.string.admin_category_items_archived, category.itemCount, category.archivedItemCount
            )
        }

        swActive.isEnabled = enabled
        swActive.isChecked = category.active
        swActive.setOnClickListener { onActive(category, swActive.isChecked) }
        btnEdit.isEnabled = enabled
        btnEdit.setOnClickListener { onRename(category) }
        btnDelete.isEnabled = enabled
        btnDelete.setOnClickListener { onDelete(category) }
    }
}
