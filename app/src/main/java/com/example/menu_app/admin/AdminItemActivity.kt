package com.example.menu_app.admin

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.bumptech.glide.Glide
import com.example.menu_app.R
import com.example.menu_app.admin.AdminItemForm.Field
import com.example.menu_app.data.MenuItem
import com.example.menu_app.databinding.ContentAdminItemBinding
import com.example.menu_app.utils.loadMenuImage

/** Adds a menu item, or edits the one whose ID is in the intent. */
class AdminItemActivity : AdminActivity() {

    private lateinit var binding: ContentAdminItemBinding
    private val viewModel: AdminItemViewModel by viewModels()

    private val itemId: String? by lazy { intent.getStringExtra(EXTRA_ITEM_ID) }
    private var original: MenuItem? = null

    private val pickPhoto =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) viewModel.setPhoto(uri)
        }

    override val titleRes: Int
        get() = if (itemId == null) R.string.admin_add_item else R.string.admin_edit_item

    override fun createContent(parent: ViewGroup): View {
        binding = ContentAdminItemBinding.inflate(layoutInflater, parent, false)
        return binding.root
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState?.getBoolean(KEY_FILLED) == true) viewModel.fieldsFilled = true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_FILLED, viewModel.fieldsFilled)
    }

    override fun onAccessGranted() {
        binding.btnChoosePhoto.setOnClickListener {
            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        binding.btnUndoPhoto.setOnClickListener { viewModel.setPhoto(null) }
        binding.btnSave.setOnClickListener { save() }

        observe(viewModel)
        viewModel.state.observe(this) { state ->
            binding.state.show(state) { viewModel.load(itemId) }
            binding.scroll.isVisible = state is LoadState.Ready
            (state as? LoadState.Ready)?.data?.let(::showForm)
        }
        viewModel.progress.observe(this, ::showProgress)
        viewModel.saved.observe(this) { if (it.take() == true) finish() }
        viewModel.load(itemId)
    }

    private fun showForm(content: AdminItemViewModel.Content) {
        original = content.original

        if (!viewModel.fieldsFilled) {
            viewModel.fieldsFilled = true
            content.original?.let(::fillFields)
        }

        binding.etCategory.setSimpleItems(content.categories.toTypedArray())
        if (content.categories.isEmpty()) {
            binding.tilCategory.helperText = getString(R.string.admin_no_open_categories)
        }

        // Errors disappear as soon as the field is corrected.
        fields().values.forEach { layout ->
            layout.editText?.doAfterTextChanged { layout.error = null }
        }
        binding.etImageUrl.doAfterTextChanged { if (viewModel.photo.value == null) showImage(null) }
        showImage(viewModel.photo.value)
        viewModel.photo.observe(this, ::showImage)
    }

    private fun fillFields(item: MenuItem) = with(binding) {
        etName.setText(item.name)
        etSubtitle.setText(item.subtitle)
        etDescription.setText(item.description)
        etPrice.setText(AdminItemForm.priceText(item.price))
        etCategory.setText(item.category, false)
        etImageUrl.setText(item.imageUrl)
        etMaxQuantity.setText(item.maxQuantity.toString())
        swAvailable.isChecked = item.available
    }

    private fun showImage(photo: Uri?) {
        val chosen = photo != null
        binding.btnUndoPhoto.isVisible = chosen
        binding.tilImageUrl.isVisible = !chosen
        binding.tvPhotoHint.setText(if (chosen) R.string.admin_photo_chosen else R.string.admin_photo_hint)

        if (photo != null) {
            Glide.with(this).load(photo).error(R.drawable.ic_food_placeholder).into(binding.ivPhoto)
        } else {
            val url = binding.etImageUrl.text.toString().trim()
            binding.ivPhoto.loadMenuImage(itemId.orEmpty(), url.takeIf { it.startsWith("https://") }.orEmpty())
        }
    }

    private fun fields() = mapOf(
        Field.NAME to binding.tilName,
        Field.PRICE to binding.tilPrice,
        Field.CATEGORY to binding.tilCategory,
        Field.IMAGE_URL to binding.tilImageUrl,
        Field.MAX_QUANTITY to binding.tilMaxQuantity
    )

    private fun save() {
        val form = with(binding) {
            AdminItemForm(
                name = etName.text.toString(),
                subtitle = etSubtitle.text.toString(),
                description = etDescription.text.toString(),
                price = etPrice.text.toString(),
                category = etCategory.text.toString(),
                // A chosen photo replaces the link.
                imageUrl = if (viewModel.photo.value == null) etImageUrl.text.toString() else "",
                maxQuantity = etMaxQuantity.text.toString(),
                available = swAvailable.isChecked
            )
        }

        val errors = form.errors(original)
        fields().forEach { (field, layout) -> layout.error = errors[field]?.let(::getString) }

        if (errors.isEmpty()) {
            viewModel.save(form)
        } else {
            fields().entries.first { it.key in errors }.value.let {
                it.requestFocus()
                it.requestRectangleOnScreen(android.graphics.Rect(0, 0, it.width, it.height))
            }
        }
    }

    private fun showProgress(progress: AdminItemViewModel.Progress) = with(binding) {
        val busy = progress != AdminItemViewModel.Progress.Idle
        val percent = (progress as? AdminItemViewModel.Progress.Uploading)?.percent

        btnSave.isEnabled = !busy
        btnChoosePhoto.isEnabled = !busy
        btnUndoPhoto.isEnabled = !busy
        tvProgress.isVisible = busy

        val waiting = percent == null || percent == 100
        if (progressSave.isIndeterminate != waiting) {
            // The indicator can only switch modes while hidden.
            progressSave.isVisible = false
            progressSave.isIndeterminate = waiting
        }
        progressSave.isVisible = busy
        percent?.let { progressSave.setProgressCompat(it, true) }

        tvProgress.text = when {
            percent != null -> getString(R.string.admin_uploading, percent)
            else -> getString(R.string.admin_saving)
        }
        if (busy) tvProgress.post { tvProgress.requestRectangleOnScreen(android.graphics.Rect(0, 0, tvProgress.width, tvProgress.height)) }
    }

    companion object {
        private const val EXTRA_ITEM_ID = "item_id"
        private const val KEY_FILLED = "fields_filled"

        fun intent(context: Context, itemId: String? = null): Intent =
            Intent(context, AdminItemActivity::class.java).putExtra(EXTRA_ITEM_ID, itemId)
    }
}
