package com.example.menu_app.admin

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.menu_app.R
import com.example.menu_app.activities.AuthActivity
import com.example.menu_app.activities.MainActivity
import com.example.menu_app.auth.UserManager
import com.example.menu_app.databinding.ActivityAdminBinding
import com.example.menu_app.databinding.ItemCategoryChipBinding
import com.example.menu_app.databinding.ViewAdminStateBinding
import com.example.menu_app.utils.applySystemBarInsets
import com.example.menu_app.utils.enableBrandEdgeToEdge
import com.google.android.material.chip.ChipGroup

/**
 * Base of every admin screen. The content stays hidden, and [onAccessGranted] is not called,
 * until the server confirms that this account is an administrator. However a screen is opened,
 * it starts here; the server also checks every request the screens make.
 */
abstract class AdminActivity : AppCompatActivity() {

    protected lateinit var frame: ActivityAdminBinding
    private val access: AdminAccessViewModel by viewModels()

    /** The account this screen was opened with. */
    private val openedBy = UserManager.currentUser?.uid

    private lateinit var content: View
    protected var hasAccess = false
        private set

    protected abstract val titleRes: Int

    /** Creates the screen below the header. It is attached and hidden by this class. */
    protected abstract fun createContent(parent: ViewGroup): View

    /** Called once per created screen, after the server has confirmed the role. */
    protected abstract fun onAccessGranted()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableBrandEdgeToEdge()

        frame = ActivityAdminBinding.inflate(layoutInflater)
        setContentView(frame.root)
        applySystemBarInsets(bottomId = R.id.adminContent)

        frame.tvAdminTitle.setText(titleRes)
        title = getString(titleRes)
        frame.btnBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        content = createContent(frame.adminContent)
        content.isVisible = false
        frame.adminContent.addView(content, 0)

        observe(access)
        access.state.observe(this) { state ->
            frame.accessState.show(state, R.string.admin_cannot_open) { access.verify() }
            if (state is LoadState.Ready && !hasAccess) {
                hasAccess = true
                content.isVisible = true
                onAccessGranted()
            }
        }
        if (access.state.value == null) access.verify()
    }

    override fun onStart() {
        super.onStart()
        // Signed out, or signed in as someone else, since this screen was opened.
        if (openedBy == null || UserManager.currentUser?.uid != openedBy) leaveAdminArea()
    }

    /** Shows a ViewModel's messages and closes the admin area if the server refuses access. */
    protected fun observe(viewModel: AdminViewModel) {
        viewModel.notice.observe(this) { notice ->
            notice.take()?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        }
        viewModel.accessLost.observe(this) { lost -> if (lost) leaveAdminArea() }
    }

    private fun leaveAdminArea() {
        if (isFinishing) return
        content.isVisible = false

        if (UserManager.isUserLoggedIn()) {
            Toast.makeText(this, R.string.admin_access_denied, Toast.LENGTH_LONG).show()
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        } else {
            openLogin()
        }
        finish()
    }

    protected fun logout() {
        UserManager.logout()
        openLogin()
        finish()
    }

    /** Clears every open screen, so Back cannot return to the admin area. */
    private fun openLogin() = startActivity(
        Intent(this, AuthActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    )
}

/** Shows progress or an error with a retry button; hidden when the data is ready. */
fun ViewAdminStateBinding.show(
    state: LoadState<*>?,
    errorTitle: Int = R.string.admin_could_not_load,
    onRetry: () -> Unit
) {
    val failed = state as? LoadState.Failed

    root.isVisible = state !is LoadState.Ready
    stateProgress.isVisible = failed == null
    stateTitle.isVisible = failed != null
    stateMessage.isVisible = failed != null
    stateRetry.isVisible = failed != null
    stateRetry.setOnClickListener { onRetry() }

    if (failed != null) {
        stateTitle.setText(errorTitle)
        stateMessage.text = failed.message
    }
}

fun ViewAdminStateBinding.showEmpty(titleRes: Int, messageRes: Int) {
    root.isVisible = true
    stateProgress.isVisible = false
    stateRetry.isVisible = false
    stateTitle.isVisible = true
    stateMessage.isVisible = true
    stateTitle.setText(titleRes)
    stateMessage.setText(messageRes)
}

/** Updates the list, and returns to its top when [view] (the search and filters) has changed. */
fun <T> RecyclerView.showRows(adapter: ListAdapter<T, *>, rows: List<T>, view: Any?) {
    val changed = view != tag
    tag = view
    adapter.submitList(rows) { if (changed) scrollToPosition(0) }
}

/** Fills the group with one chip per option. Does nothing if the same options are shown. */
fun <T> ChipGroup.showOptions(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    if (tag == options) return
    tag = options

    setOnCheckedStateChangeListener(null)
    removeAllViews()

    val byId = options.associate { (option, label) ->
        val chip = ItemCategoryChipBinding.inflate(
            LayoutInflater.from(context), this, false
        ).root
        chip.id = View.generateViewId()
        chip.text = label
        // These chips are rebuilt from the ViewModel, not from saved view state.
        chip.isSaveEnabled = false
        addView(chip)
        if (option == selected) check(chip.id)
        chip.id to option
    }

    setOnCheckedStateChangeListener { _, checked ->
        checked.firstOrNull()?.let { onSelect(byId.getValue(it)) }
    }
}
