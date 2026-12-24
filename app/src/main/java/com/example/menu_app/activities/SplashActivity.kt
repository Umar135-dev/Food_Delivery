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
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.example.menu_app.R
import com.example.menu_app.auth.UserManager
import com.example.menu_app.views.SplashDrumView
import kotlin.math.pow

/** All adjustable splash timings and visual settings are kept in this block. */
internal object SplashTiming {
    // Scene A: Android system splash, measured from process start.
    const val LOGO_HOLD_MS = 2_650L
    const val MIN_ON_CREATE_HOLD_MS = 600L

    // Reduced motion: use the system splash only.
    const val REDUCED_MOTION_HOLD_MS = 800L
    const val REDUCED_MOTION_MIN_ON_CREATE_HOLD_MS = 300L

    // Scene B: cross-fade is included in the 2420ms S timeline.
    const val CROSSFADE_MS = 120f

    // Scenes C and D: rotation.
    const val SPIN_UP_S = 990f
    const val INITIAL_ROTATION_REFERENCE_S = 160f
    const val INITIAL_ROTATION_SPEED_DPS = 22f
    const val ROTATION_ACCELERATION_DPS2 = 400f
    const val ROTATION_AT_SPIN_UP_DEGREES = 18.26f

    // Scene D: zoom.
    const val ZOOM_REFERENCE_SPAN_MS = 560f
    const val ZOOM_POWER = 2.4f
    const val ZOOM_GAIN = 1.48f

    // Scene E: white flash; the drum is hidden at the peak.
    const val FLASH_START_S = 1_520f
    const val FLASH_PEAK_S = 1_620f
    const val FLASH_END_S = 1_690f
    const val FLASH_PEAK_ALPHA = 0.83f

    // Scene F: gold hold ends at 2420ms; 2650 + 2420 = 5070ms total.
    const val END_S = 2_420f

    // One named resource selector controls all brand lettering.
    val BRAND_LETTER_COLOR_RESOURCE: Int = R.color.drink_brown

    fun rotationDegrees(elapsedS: Float): Float {
        return if (elapsedS <= SPIN_UP_S) {
            INITIAL_ROTATION_SPEED_DPS *
                    (elapsedS - INITIAL_ROTATION_REFERENCE_S) / 1_000f
        } else {
            val t = (elapsedS - SPIN_UP_S) / 1_000f
            ROTATION_AT_SPIN_UP_DEGREES +
                    INITIAL_ROTATION_SPEED_DPS * t +
                    0.5f * ROTATION_ACCELERATION_DPS2 * t * t
        }
    }

    fun zoomScale(elapsedS: Float): Float {
        if (elapsedS <= SPIN_UP_S) return 1f
        val u = (elapsedS - SPIN_UP_S) / ZOOM_REFERENCE_SPAN_MS
        return 1f + ZOOM_GAIN * u.pow(ZOOM_POWER)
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
    private var drumView: SplashDrumView? = null
    private var flashView: View? = null
    private var systemSplashView: View? = null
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
        val processStartUptime = Process.getStartUptimeMillis()
        val onCreateUptime = SystemClock.uptimeMillis()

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

        val requiredHold = if (reducedMotion) {
            SplashTiming.REDUCED_MOTION_HOLD_MS
        } else {
            SplashTiming.LOGO_HOLD_MS
        }
        val minimumActivityHold = if (reducedMotion) {
            SplashTiming.REDUCED_MOTION_MIN_ON_CREATE_HOLD_MS
        } else {
            SplashTiming.MIN_ON_CREATE_HOLD_MS
        }
        val releaseAt = maxOf(
            processStartUptime + requiredHold,
            onCreateUptime + minimumActivityHold
        )

        // Must be installed before super.onCreate(). The process clock includes
        // application startup, so the logo is not held for a second extra delay.
        val splashScreen = installSplashScreen()
        splashScreen.setKeepOnScreenCondition {
            shouldPlaySplash &&
                    !SplashGate.wasInterrupted &&
                    SystemClock.uptimeMillis() < releaseAt
        }

        super.onCreate(savedInstanceState)

        // The activity window behind the system splash is always the light page colour.
        window.setBackgroundDrawableResource(R.color.surface_page)
        configureLightEdgeToEdge()

        if (!shouldPlaySplash) {
            navigateToNextScreen()
            return
        }

        SplashGate.hasPlayed = true
        SplashGate.wasInterrupted = false

        // Back is consumed for both the animated and reduced-motion splash.
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = Unit
            }
        )

        if (reducedMotion) {
            splashScreen.setOnExitAnimationListener { provider ->
                provider.remove()
                navigateToNextScreen()
            }
            return
        }

        // This layout is ready behind the system splash before the exit callback.
        setContentView(R.layout.activity_splash)
        val root = findViewById<View>(R.id.rootSplash)
        root.contentDescription = getString(R.string.splash_brand_name)
        root.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES

        drumView = findViewById(R.id.splashDrum)
        flashView = findViewById(R.id.flashOverlay)
        drumView?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        flashView?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO

        drumView?.alpha = 0f
        drumView?.visibility = View.VISIBLE
        flashView?.alpha = 0f
        flashView?.visibility = View.INVISIBLE

        splashScreen.setOnExitAnimationListener { provider ->
            systemSplashView = provider.view
            removeSystemSplash = { provider.remove() }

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

    /** One linear S clock includes the 120ms cross-fade and ends at 2420ms. */
    private fun startMeasuredTimeline() {
        if (
            timelineStarted ||
            navigationStarted ||
            isFinishing ||
            isDestroyed
        ) return

        val drum = drumView ?: return
        val flash = flashView ?: return
        timelineStarted = true

        drum.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        flash.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        drum.alpha = 0f
        drum.visibility = View.VISIBLE
        flash.alpha = 0f
        flash.visibility = View.INVISIBLE

        val animator = ValueAnimator.ofFloat(0f, SplashTiming.END_S).apply {
            duration = SplashTiming.END_S.toLong()
            interpolator = LinearInterpolator()

            addUpdateListener { runningAnimator ->
                val s = SplashTiming.END_S * runningAnimator.animatedFraction

                // Cross-fade the system logo into the custom gold/drum layout.
                val crossfade = (s / SplashTiming.CROSSFADE_MS).coerceIn(0f, 1f)
                systemSplashView?.alpha = 1f - crossfade
                drum.alpha = crossfade
                if (s >= SplashTiming.CROSSFADE_MS) {
                    removeSystemSplashSafely()
                }

                // The view derives phi(S) and zoom(S) and renders the exact projection.
                if (s >= SplashTiming.FLASH_PEAK_S) {
                    drum.visibility = View.GONE
                } else {
                    drum.visibility = View.VISIBLE
                    drum.renderFor(s)
                }

                val flashAlpha = flashAlphaAt(s)
                flash.alpha = flashAlpha
                flash.visibility = if (flashAlpha > 0f) {
                    View.VISIBLE
                } else {
                    View.INVISIBLE
                }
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

    private fun flashAlphaAt(s: Float): Float {
        return when {
            s < SplashTiming.FLASH_START_S -> 0f
            s <= SplashTiming.FLASH_PEAK_S -> {
                SplashTiming.FLASH_PEAK_ALPHA *
                        (s - SplashTiming.FLASH_START_S) /
                        (SplashTiming.FLASH_PEAK_S - SplashTiming.FLASH_START_S)
            }
            s <= SplashTiming.FLASH_END_S -> {
                SplashTiming.FLASH_PEAK_ALPHA *
                        (1f - (s - SplashTiming.FLASH_PEAK_S) /
                                (SplashTiming.FLASH_END_S - SplashTiming.FLASH_PEAK_S))
            }
            else -> 0f
        }.coerceIn(0f, SplashTiming.FLASH_PEAK_ALPHA)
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

        startActivity(nextIntent)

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

        finish()
    }

    private fun removeSystemSplashSafely() {
        val remove = removeSystemSplash
        removeSystemSplash = null
        systemSplashView = null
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

        drumView?.setLayerType(View.LAYER_TYPE_NONE, null)
        flashView?.setLayerType(View.LAYER_TYPE_NONE, null)
    }
}
