package com.example.menu_app.views

import android.content.Context
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface

/** The ZAYQA lettering shared by the splash drum and the final wordmark. */
internal object SplashTypography {

    const val LETTER_SPACING_EM = 0.05f
    private const val FONT_ASSET_PATH = "fonts/BowlbyOne-Regular.ttf"

    fun typeface(context: Context): Typeface =
        try {
            Typeface.createFromAsset(context.assets, FONT_ASSET_PATH)
        } catch (_: RuntimeException) {
            Typeface.create("sans-serif-black", Typeface.NORMAL)
        }

    /** Exact outline bounds of [text], without the side bearings. */
    fun inkBounds(paint: Paint, text: String): RectF {
        val path = Path()
        paint.getTextPath(text, 0, text.length, 0f, 0f, path)
        return RectF().also { path.computeBounds(it, true) }
    }

    /** Measured on a flat capital, so the tail of the Q does not count as cap height. */
    fun capHeight(paint: Paint): Float {
        val bounds = Rect()
        paint.getTextBounds("Z", 0, 1, bounds)
        return bounds.height().toFloat()
    }
}
