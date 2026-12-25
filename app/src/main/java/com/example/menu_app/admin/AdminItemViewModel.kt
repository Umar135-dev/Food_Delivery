package com.example.menu_app.admin

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.bumptech.glide.Glide
import com.example.menu_app.R
import com.example.menu_app.data.MenuItem
import com.example.menu_app.repository.MenuRepository
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors

/** Adds or edits one menu item. */
class AdminItemViewModel(application: Application) : AdminViewModel(application) {

    /** [original] is null when adding a new item. */
    data class Content(val original: MenuItem?, val categories: List<String>)

    sealed interface Progress {
        data object Idle : Progress
        data class Uploading(val percent: Int) : Progress
        data object Saving : Progress
    }

    private val menuRepository = MenuRepository()
    private val imageExecutor = Executors.newSingleThreadExecutor()

    private val _state = MutableLiveData<LoadState<Content>>()
    val state: LiveData<LoadState<Content>> get() = _state

    private val _progress = MutableLiveData<Progress>(Progress.Idle)
    val progress: LiveData<Progress> get() = _progress

    private val _saved = MutableLiveData<OneTime<Boolean>>()
    val saved: LiveData<OneTime<Boolean>> get() = _saved

    private val _photo = MutableLiveData<Uri?>()
    /** A photo chosen on this device. It is uploaded when the item is saved. */
    val photo: LiveData<Uri?> get() = _photo

    /** Remembered, so saving again after an error does not upload the same photo twice. */
    private var uploadedUrl: String? = null

    /** Whether the fields were already filled from the item, so rotation keeps typed text. */
    var fieldsFilled = false

    fun load(itemId: String?) {
        if (_state.value is LoadState.Loading || _state.value is LoadState.Ready) return
        _state.value = LoadState.Loading

        repository.getCategories { result ->
            result.onSuccess { all ->
                val open = all.filter { it.active }.map { it.name }
                if (itemId == null) _state.value = LoadState.Ready(Content(null, open))
                else loadItem(itemId, open)
            }.onFailure { _state.value = LoadState.Failed(describe(it)) }
        }
    }

    private fun loadItem(id: String, categories: List<String>) {
        menuRepository.getItem(id) { result ->
            _state.value = result.fold(
                // The item's own category stays selectable, even when closed to new items.
                { LoadState.Ready(Content(it, (categories + it.category).distinct().sorted())) },
                { LoadState.Failed(text(R.string.menu_error_message)) }
            )
        }
    }

    fun setPhoto(uri: Uri?) {
        if (isBusy()) return
        _photo.value = uri
        uploadedUrl = null
    }

    fun save(form: AdminItemForm) {
        val original = (_state.value as? LoadState.Ready)?.data?.original
        val uri = _photo.value
        if (isBusy()) return

        if (uri == null) {
            send(form, original)
            return
        }

        uploadedUrl?.let {
            send(form.copy(imageUrl = it), original)
            return
        }

        _progress.value = Progress.Uploading(0)
        imageExecutor.execute {
            val jpeg = runCatching { readAsJpeg(uri) }.getOrNull()
            _progress.postValue(Progress.Uploading(0))

            if (jpeg == null) {
                notifyFromBackground(text(R.string.admin_error_photo))
                _progress.postValue(Progress.Idle)
                return@execute
            }

            repository.uploadImage(
                jpeg,
                onProgress = { _progress.postValue(Progress.Uploading(it)) }
            ) { result ->
                result.onSuccess {
                    uploadedUrl = it
                    send(form.copy(imageUrl = it), original)
                }.onFailure(::saveFailed)
            }
        }
    }

    private fun send(form: AdminItemForm, original: MenuItem?) {
        val fields = form.changes(original)

        if (original != null && fields.isEmpty()) {
            _progress.value = Progress.Idle
            notify(text(R.string.admin_no_changes))
            return
        }

        _progress.value = Progress.Saving
        val onResult: (Result<Unit>) -> Unit = { result ->
            result.onSuccess {
                notify(
                    text(
                        if (original == null) R.string.admin_item_added else R.string.admin_item_saved,
                        form.name.trim()
                    )
                )
                _saved.value = OneTime(true)
            }.onFailure(::saveFailed)
        }

        if (original == null) repository.createItem(fields, onResult)
        else repository.updateItem(original.id, fields, onResult)
    }

    private fun saveFailed(error: Throwable) {
        _progress.value = Progress.Idle
        notifyFailure(error)
    }

    private fun isBusy() = _progress.value != Progress.Idle

    /** Shrinks the photo to at most 1280 px, upright and without its location data. */
    private fun readAsJpeg(uri: Uri): ByteArray {
        val target = Glide.with(getApplication<Application>())
            .asBitmap().load(uri).disallowHardwareConfig().centerInside().submit(MAX_PHOTO_SIZE, MAX_PHOTO_SIZE)

        try {
            val photo = target.get()
            // JPEG has no transparency; without this, transparent areas would turn black.
            val flat = Bitmap.createBitmap(photo.width, photo.height, Bitmap.Config.ARGB_8888)
            Canvas(flat).apply {
                drawColor(Color.WHITE)
                drawBitmap(photo, 0f, 0f, null)
            }
            return ByteArrayOutputStream().also {
                flat.compress(Bitmap.CompressFormat.JPEG, 85, it)
                flat.recycle()
            }.toByteArray()
        } finally {
            Glide.with(getApplication<Application>()).clear(target)
        }
    }

    override fun onCleared() = imageExecutor.shutdown()

    private companion object {
        const val MAX_PHOTO_SIZE = 1280
    }
}
