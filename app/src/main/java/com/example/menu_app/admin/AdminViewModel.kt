package com.example.menu_app.admin

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.example.menu_app.repository.AdminRepository

/** What a list or detail area shows. */
sealed interface LoadState<out T> {
    data object Loading : LoadState<Nothing>
    data class Failed(val message: String) : LoadState<Nothing>
    data class Ready<T>(val data: T) : LoadState<T>
}

/** A message or event that is handled once, also after the screen rotates. */
class OneTime<T>(value: T) {
    private var value: T? = value
    fun take(): T? = value.also { value = null }
}

/** Shared by the admin screens: messages, and noticing when admin access has ended. */
abstract class AdminViewModel(application: Application) : AndroidViewModel(application) {

    protected val repository = AdminRepository()

    private val _notice = MutableLiveData<OneTime<String>>()
    val notice: LiveData<OneTime<String>> get() = _notice

    private val _accessLost = MutableLiveData(false)
    val accessLost: LiveData<Boolean> get() = _accessLost

    protected fun text(id: Int, vararg args: Any): String =
        getApplication<Application>().getString(id, *args)

    protected fun notify(message: String) {
        _notice.value = OneTime(message)
    }

    protected fun notifyFromBackground(message: String) {
        _notice.postValue(OneTime(message))
    }

    /** Returns the text to show, and closes the admin area if access was refused. */
    protected fun describe(error: Throwable): String {
        if (AdminRepository.isAccessError(error)) _accessLost.value = true
        return AdminRepository.describe(error)
    }

    protected fun notifyFailure(error: Throwable) {
        val message = describe(error)
        if (_accessLost.value != true) notify(message)
    }
}

/** Asks the server whether the signed-in account is an administrator. Never saved on the device. */
class AdminAccessViewModel(application: Application) : AdminViewModel(application) {

    private val _state = MutableLiveData<LoadState<Unit>>()
    val state: LiveData<LoadState<Unit>> get() = _state

    fun verify() {
        if (_state.value is LoadState.Loading) return
        _state.value = LoadState.Loading

        repository.verifyAccess { result ->
            result.onSuccess { isAdmin ->
                if (isAdmin) _state.value = LoadState.Ready(Unit)
                else describe(IllegalStateException("Not an administrator."))
            }.onFailure { error ->
                val message = describe(error)
                if (accessLost.value != true) _state.value = LoadState.Failed(message)
            }
        }
    }
}
