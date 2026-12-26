package com.example.menu_app.views

import android.content.Context
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import com.example.menu_app.R
import java.util.Locale

/**
 * Draws vertical ZAYQA columns on a turning cylinder. Three of them face the viewer.
 * All sizes come from the view's width and height. Nothing is allocated in onDraw().
 */
class SplashDrumView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private companion object {
        const val BUILD_TEXT_SIZE_PX = 100f

        /** android.graphics.Camera measures its location in units of 72 pixels. */
        const val CAMERA_UNIT_PX = 72f
    }

    /** Rotation of the drum around its vertical axis. */
    var phaseDeg = 0f
        set(value) {
            field = value
            invalidate()
        }

    /** Zoom around the window centre. */
    var drumScale = 1f
        set(value) {
            field = value
            invalidate()
        }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = BUILD_TEXT_SIZE_PX
        letterSpacing = SplashTypography.LETTER_SPACING_EM
        typeface = SplashTypography.typeface(context)
    }

    private val frontColor = context.getColor(R.color.zayqa_drum_front)
    private val sideColor = context.getColor(R.color.zayqa_drum_side)

    private val wordPath = Path()
    private val wordBounds = RectF()
    private var buildCapHeight = 0f

    /** The word centred on the origin, reading bottom to top and top to bottom. */
    private val upwardPath = Path()
    private val downwardPath = Path()

    private val camera = Camera()
    private val columnMatrix = Matrix()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO

        val word = context.getString(R.string.splash_brand_name).uppercase(Locale.ROOT)
        textPaint.getTextPath(word, 0, word.length, 0f, 0f, wordPath)
        wordPath.computeBounds(wordBounds, true)
        buildCapHeight = SplashTypography.capHeight(textPaint)
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        if (width <= 0 || height <= 0 || buildCapHeight <= 0f) return

        val capHeight = SplashDrumProjection.capHeight(
            width = width.toFloat(),
            height = height.toFloat(),
            lengthPerCapHeight = wordBounds.width() / buildCapHeight
        )
        val scale = capHeight * SplashDrumProjection.frontSizeToDrumSize / buildCapHeight

        // Centre the capitals on the origin, then scale and turn them.
        columnMatrix.setTranslate(-wordBounds.centerX(), buildCapHeight / 2f)
        columnMatrix.postScale(scale, scale)
        columnMatrix.postRotate(-90f)
        wordPath.transform(columnMatrix, upwardPath)
        columnMatrix.postRotate(180f)
        wordPath.transform(columnMatrix, downwardPath)

        camera.setLocation(0f, 0f, -SplashDrumProjection.CAMERA_DISTANCE_RATIO * width / CAMERA_UNIT_PX)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val saveCount = canvas.save()
        canvas.scale(drumScale, drumScale, width / 2f, height / 2f)
        canvas.translate(
            width / 2f,
            SplashDrumProjection.BAND_CENTER_Y_RATIO * height -
                    SplashDrumProjection.frontCenterOffset * width
        )

        for (column in -SplashDrumProjection.LAST_COLUMN..SplashDrumProjection.LAST_COLUMN) {
            val angle = SplashDrumProjection.columnAngleDegrees(phaseDeg, column)
            if (!SplashDrumProjection.isVisible(angle)) continue

            // Move the word out to the drum's surface, turn it, then tilt the whole drum.
            camera.save()
            camera.rotateX(-SplashDrumProjection.TILT_DEGREES)
            camera.rotateY(angle)
            camera.translate(0f, 0f, -SplashDrumProjection.RADIUS_RATIO * width)
            camera.getMatrix(columnMatrix)
            camera.restore()

            textPaint.color = ColorUtils.blendARGB(
                frontColor,
                sideColor,
                SplashDrumProjection.sideAmount(angle)
            )
            val path =
                if (SplashDrumProjection.readsUpward(column)) upwardPath else downwardPath

            val columnSave = canvas.save()
            canvas.concat(columnMatrix)
            canvas.drawPath(path, textPaint)
            canvas.restoreToCount(columnSave)
        }
        canvas.restoreToCount(saveCount)
    }
}
