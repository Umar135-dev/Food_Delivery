package com.example.menu_app.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View

class RotatingBrandTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val brandText =
        "FOOD DELIVERY   •   FOOD DELIVERY   •   FOOD DELIVERY"

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#956800")
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        textSize = 14f * resources.displayMetrics.scaledDensity
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val availableWidth =
            (width - paddingLeft - paddingRight).toFloat()

        if (availableWidth <= 0f) return

        val originalTextSize =
            14f * resources.displayMetrics.scaledDensity

        textPaint.textSize = originalTextSize

        val measuredTextWidth =
            textPaint.measureText(brandText)

        if (measuredTextWidth > availableWidth) {
            val scaleFactor = availableWidth / measuredTextWidth
            textPaint.textSize = originalTextSize * scaleFactor
        }

        val centerX =
            paddingLeft + availableWidth / 2f

        val centerY = height / 2f

        val baseline = centerY -
                (textPaint.ascent() + textPaint.descent()) / 2f

        canvas.drawText(
            brandText,
            centerX,
            baseline,
            textPaint
        )
    }
}