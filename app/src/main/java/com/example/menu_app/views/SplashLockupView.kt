package com.example.menu_app.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.menu_app.R
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The splash composition: the round bike badge above the ZAYQA wordmark.
 *
 * At [badgeProgress] 0 the badge matches the Android system splash icon in size and position,
 * so one can replace the other without a visible change. At 1 it has reached its final place.
 */
class SplashLockupView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private companion object {
        /** Canvas of a system splash icon without an icon background. */
        const val SYSTEM_ICON_CANVAS_DP = 288f

        /** The visible circle of splash_bike_badge.png, as a share of its canvas. */
        const val CIRCLE_IN_CANVAS = 452f / 684f

        /**
         * The final badge puts the bike exactly over the logo on the Get Started screen, which
         * is 220dp wide and centred 140dp above the middle of the area below the status bar
         * (activity_get_started.xml). The badge is larger than that logo because of its rim and
         * ring.
         */
        const val BADGE_DP = 220f * 452f / 388f
        const val BADGE_ABOVE_CENTER_DP = 140f
        const val BADGE_MAX_WIDTH_RATIO = 0.8f

        /** Relative to the final badge diameter. */
        const val GAP_RATIO = 0.14f
        const val WORD_WIDTH_RATIO = 0.95f
        const val WORD_RISE_RATIO = 0.08f
    }

    /** 0 to 1: from the system splash icon to the final size and place. */
    var badgeProgress = 0f
        set(value) {
            field = value
            invalidate()
        }

    /** 0 to 1: the wordmark fades in while it rises a little. */
    var wordProgress = 0f
        set(value) {
            field = value
            invalidate()
        }

    /** Vertical centre of the system splash icon in this view. The middle if it is not known. */
    var systemIconCenterY: Float? = null
        set(value) {
            field = value
            invalidate()
        }

    private val badge = AppCompatResources.getDrawable(context, R.drawable.splash_bike_badge)
    private val word = context.getString(R.string.splash_brand_name).uppercase(Locale.ROOT)
    private val wordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.zayqa_plum)
        typeface = SplashTypography.typeface(context)
        letterSpacing = SplashTypography.LETTER_SPACING_EM
    }

    private val density = resources.displayMetrics.density
    private val startCanvasSize = SYSTEM_ICON_CANVAS_DP * density
    private var endCanvasSize = 0f
    private var wordX = 0f
    private var wordBelowBadgeCenter = 0f
    private var wordRise = 0f
    private var topInset = 0

    init {
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            topInset = insets.getInsets(WindowInsetsCompat.Type.systemBars()).top
            invalidate()
            insets
        }
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        if (width <= 0 || height <= 0) return

        val diameter = min(BADGE_DP * density, BADGE_MAX_WIDTH_RATIO * width)

        wordPaint.textSize = 100f
        val ink = SplashTypography.inkBounds(wordPaint, word)
        val scale = WORD_WIDTH_RATIO * diameter / ink.width()
        wordPaint.textSize = 100f * scale

        endCanvasSize = diameter / CIRCLE_IN_CANVAS
        wordX = width / 2f - ink.centerX() * scale
        wordBelowBadgeCenter =
            diameter * (0.5f + GAP_RATIO) + SplashTypography.capHeight(wordPaint)
        wordRise = WORD_RISE_RATIO * diameter
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val centerX = width / 2f
        val endCenterY = (height + topInset) / 2f - BADGE_ABOVE_CENTER_DP * density
        val centerY = mix(systemIconCenterY ?: (height / 2f), endCenterY, badgeProgress)
        val half = mix(startCanvasSize, endCanvasSize, badgeProgress) / 2f
        badge?.let {
            // Bounds are whole pixels, so scale the canvas to keep the movement smooth.
            val size = endCanvasSize.roundToInt()
            it.setBounds(0, 0, size, size)
            val saveCount = canvas.save()
            canvas.translate(centerX - half, centerY - half)
            canvas.scale(2f * half / size, 2f * half / size)
            it.draw(canvas)
            canvas.restoreToCount(saveCount)
        }

        if (wordProgress > 0f) {
            wordPaint.alpha = (255 * wordProgress).roundToInt()
            val baseline = endCenterY + wordBelowBadgeCenter + wordRise * (1f - wordProgress)
            canvas.drawText(word, wordX, baseline, wordPaint)
        }
    }

    private fun mix(from: Float, to: Float, amount: Float) = from + (to - from) * amount
}
