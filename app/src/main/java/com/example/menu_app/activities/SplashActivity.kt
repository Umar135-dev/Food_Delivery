package com.example.menu_app.activities

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityOptionsCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.example.menu_app.R
import com.example.menu_app.auth.UserManager
import com.example.menu_app.views.SplashLockupView
import kotlin.concurrent.thread

/**
 * Splash timeline, in milliseconds from the moment the system splash hands over. The badge eases
 * from the system icon's place to its final one while the wordmark appears below it.
 */
internal object SplashTiming {
    const val BADGE_MS = 450L
    const val WORD_START_MS = 150L
    const val WORD_MS = 350L

    /** Long enough to read the name once, within the 1,000 ms that Android recommends. */
    const val HOLD_MS = 250L
    const val TOTAL_MS = WORD_START_MS + WORD_MS + HOLD_MS

    fun badgeProgress(ms: Float): Float = easeInOut(ms / BADGE_MS)

    fun wordProgress(ms: Float): Float = easeOut((ms - WORD_START_MS) / WORD_MS)

    private fun easeInOut(fraction: Float): Float {
        val x = fraction.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    private fun easeOut(fraction: Float): Float {
        val remaining = 1f - fraction.coerceIn(0f, 1f)
        return 1f - remaining * remaining
    }
}

/** Process-level guard: the launcher splash is played only once per process. */
internal object SplashGate {
    @Volatile
    var hasPlayed: Boolean = false

    @Volatile
    var wasInterrupted: Boolean = false
}

class SplashActivity : AppCompatActivity() {

    private val mainHandler = Handler(Looper.getMainLooper())

    private var timelineAnimator: ValueAnimator? = null
    private var lockupView: SplashLockupView? = null
    private var removeSystemSplash: (() -> Unit)? = null

    private var shouldPlaySplash = false
    private var reducedMotion = false
    private var navigationStarted = false
    private var timelineStarted = false

    private val finishAfterInterruption = Runnable {
        if (
            SplashGate.wasInterrupted &&
            !navigationStarted &&
            !isFinishing &&
            !isDestroyed
        ) {
            SplashGate.wasInterrupted = false
            removeSystemSplashSafely()
            navigateToNextScreen()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val isLauncherIntent =
            intent.action == Intent.ACTION_MAIN &&
                    intent.hasCategory(Intent.CATEGORY_LAUNCHER)

        // A restored launcher activity counts as already visited, even if Android
        // recreated the process from saved state before the hand-off completed.
        if (isLauncherIntent && savedInstanceState != null) {
            SplashGate.hasPlayed = true
        }

        shouldPlaySplash =
            savedInstanceState == null &&
                    isLauncherIntent &&
                    !SplashGate.hasPlayed

        reducedMotion = !areSystemAnimationsEnabled()

        // Must be installed before super.onCreate(). It stays only until the first frame is ready.
        val splashScreen = installSplashScreen()

        super.onCreate(savedInstanceState)

        // The activity window behind the system splash has the same colour.
        window.setBackgroundDrawableResource(R.color.surface_page_alt)
        configureLightEdgeToEdge()

        if (shouldPlaySplash) {
            SplashGate.hasPlayed = true
            SplashGate.wasInterrupted = false
        }
        if (!shouldPlaySplash || reducedMotion) {
            navigateToNextScreen()
            return
        }

        // Loading the saved session is slow the first time. Doing it now, off the main thread,
        // keeps navigateToNextScreen() from freezing on the last frame.
        thread(name = "splash-session") { UserManager.isUserLoggedIn() }

        // Back is consumed while the splash plays.
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = Unit
            }
        )

        // This layout is ready behind the system splash before the exit callback.
        setContentView(R.layout.activity_splash)
        val root = findViewById<View>(R.id.rootSplash)
        root.contentDescription = getString(R.string.splash_brand_name)
        root.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES

        lockupView = findViewById(R.id.splashLockup)
        lockupView?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO

        splashScreen.setOnExitAnimationListener { provider ->
            removeSystemSplash = { provider.remove() }

            // Start exactly where the system icon is, so the hand-off cannot be seen.
            val lockup = lockupView
            val icon = provider.iconView
            if (lockup != null && icon.height > 0) {
                val iconPosition = IntArray(2).also(icon::getLocationInWindow)
                val lockupPosition = IntArray(2).also(lockup::getLocationInWindow)
                lockup.systemIconCenterY =
                    iconPosition[1] + icon.height / 2f - lockupPosition[1]
            }

            // If Home/background interrupted the splash before this callback,
            // do not start the animation when the activity returns.
            if (SplashGate.wasInterrupted || navigationStarted || isFinishing) {
                removeSystemSplashSafely()
                if (!navigationStarted) navigateToNextScreen()
                return@setOnExitAnimationListener
            }

            startMeasuredTimeline()
        }
    }

    override fun onStart() {
        super.onStart()
        if (SplashGate.wasInterrupted && !navigationStarted) {
            mainHandler.post(finishAfterInterruption)
        }
    }

    override fun onNewIntent(newIntent: Intent) {
        super.onNewIntent(newIntent)
        // The most recent notification/deep-link payload is forwarded at hand-off.
        setIntent(newIntent)
        if (SplashGate.wasInterrupted && !navigationStarted) {
            mainHandler.removeCallbacks(finishAfterInterruption)
            mainHandler.post(finishAfterInterruption)
        }
    }

    override fun onStop() {
        if (shouldPlaySplash && !navigationStarted) {
            SplashGate.wasInterrupted = true
            cancelSplashWork()
            removeSystemSplashSafely()
        }
        super.onStop()
    }

    override fun onDestroy() {
        cancelSplashWork()
        removeSystemSplashSafely()
        super.onDestroy()
    }

    private fun configureLightEdgeToEdge() {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                Color.TRANSPARENT,
                Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                Color.TRANSPARENT,
                Color.TRANSPARENT
            )
        )
    }

    /** One linear clock drives both parts, so they cannot drift apart. */
    private fun startMeasuredTimeline() {
        if (
            timelineStarted ||
            navigationStarted ||
            isFinishing ||
            isDestroyed
        ) return

        val lockup = lockupView ?: return
        timelineStarted = true

        // The same badge is already drawn behind the system splash.
        removeSystemSplashSafely()

        val animator = ValueAnimator.ofFloat(0f, SplashTiming.TOTAL_MS.toFloat()).apply {
            duration = SplashTiming.TOTAL_MS
            interpolator = LinearInterpolator()

            addUpdateListener { runningAnimator ->
                val ms = runningAnimator.animatedValue as Float
                lockup.badgeProgress = SplashTiming.badgeProgress(ms)
                lockup.wordProgress = SplashTiming.wordProgress(ms)
            }

            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false

                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (!cancelled && !navigationStarted) {
                        navigateToNextScreen()
                    }
                }
            })
        }

        timelineAnimator = animator
        animator.start()
    }

    private fun areSystemAnimationsEnabled(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ValueAnimator.areAnimatorsEnabled()
        } else {
            Settings.Global.getFloat(
                contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) != 0f
        }
    }

    private fun navigateToNextScreen() {
        if (navigationStarted || isFinishing || isDestroyed) return

        navigationStarted = true
        SplashGate.wasInterrupted = false
        cancelSplashWork()
        removeSystemSplashSafely()

        val destination: Class<out Activity> =
            if (UserManager.isUserLoggedIn()) {
                MainActivity::class.java
            } else {
                GetStartedActivity::class.java
            }

        // Copy the incoming intent so extras, data, action and deep-link payload survive.
        val nextIntent = Intent(intent).apply {
            setClass(this@SplashActivity, destination)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            removeCategory(Intent.CATEGORY_LAUNCHER)
        }

        if (timelineStarted) {
            // The next screen fades in over the splash.
            val fade = ActivityOptionsCompat.makeCustomAnimation(
                this,
                R.anim.splash_enter,
                R.anim.splash_hold
            )
            startActivity(nextIntent, fade.toBundle())
        } else {
            startActivity(nextIntent)
            skipTransition()
        }

        finish()
    }

    private fun skipTransition() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(
                Activity.OVERRIDE_TRANSITION_CLOSE,
                0,
                0
            )
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun removeSystemSplashSafely() {
        val remove = removeSystemSplash
        removeSystemSplash = null
        remove?.invoke()
    }

    private fun cancelSplashWork() {
        mainHandler.removeCallbacksAndMessages(null)

        timelineAnimator?.let { animator ->
            animator.removeAllUpdateListeners()
            animator.removeAllListeners()
            animator.cancel()
        }
        timelineAnimator = null
    }
}
