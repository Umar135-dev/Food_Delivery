package com.example.menu_app.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import com.example.menu_app.R
import com.example.menu_app.activities.SplashTiming
import java.util.Locale

/**
 * Draws the eight-panel, vertically rotating Zayqa drum.
 * Paint, Path, Matrix, RectF and numeric arrays are reused; no objects are
 * created by renderFor() or onDraw().
 */
class SplashDrumView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private companion object {
        const val FONT_ASSET_PATH = "fonts/BowlbyOne-Regular.ttf"
        const val BUILD_TEXT_SIZE_PX = 100f
        const val CAP_HEIGHT_FACTOR = 0.757f
        const val HORIZONTAL_GLYPH_SCALE = 1.2f
        const val LETTER_ADVANCE_CAP_HEIGHT_RATIO = 0.20f
        const val STROKE_CAP_HEIGHT_RATIO = 0.12f
    }

    private val textTypeface: Typeface = loadDisplayTypeface(context)

    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        textSize = BUILD_TEXT_SIZE_PX
        typeface = textTypeface
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeWidth = STROKE_CAP_HEIGHT_RATIO *
                CAP_HEIGHT_FACTOR * BUILD_TEXT_SIZE_PX
        typeface = textTypeface
    }

    private val letterPath = Path()
    private val ringPath = Path()
    private val wordPath = Path()
    private val clockwiseWordPath = Path()
    private val counterClockwiseWordPath = Path()

    private val transformMatrix = Matrix()
    private val sourceWordBounds = RectF()
    private val rotatedWordBounds = RectF()

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = context.getColor(SplashTiming.BRAND_LETTER_COLOR_RESOURCE)
        isSubpixelText = true
    }

    private val projection = SplashProjectionBuffer()
    private val drawOrder = IntArray(SplashDrumProjection.PANEL_COUNT)
    private val panelSourceQuad = FloatArray(8)

    private var inkWidth = 0f
    private var inkHeight = 0f
    private var currentPhi = 0f
    private var currentZoom = 1f
    private var panelPathsReady = false

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(false)
        buildWordPath()
    }

    /** The Activity's single ValueAnimator calls this with S in milliseconds. */
    fun renderFor(elapsedS: Float) {
        val s = elapsedS.coerceIn(0f, SplashTiming.END_S)
        currentPhi = SplashTiming.rotationDegrees(s)
        currentZoom = SplashTiming.zoomScale(s)
        invalidate()
    }

    private fun buildWordPath() {
        wordPath.reset()

        val brand = context.getString(R.string.splash_brand_name)
            .uppercase(Locale.ROOT)
        val capHeight = CAP_HEIGHT_FACTOR * BUILD_TEXT_SIZE_PX
        val advanceGap = LETTER_ADVANCE_CAP_HEIGHT_RATIO * capHeight
        var x = 0f
        var index = 0

        while (index < brand.length) {
            val character = brand.substring(index, index + 1)

            letterPath.reset()
            glyphPaint.getTextPath(
                character,
                0,
                1,
                x,
                0f,
                letterPath
            )

            // Widen each glyph around its own origin, not the word's origin.
            transformMatrix.setScale(
                HORIZONTAL_GLYPH_SCALE,
                1f,
                x,
                0f
            )
            letterPath.transform(transformMatrix)

            // Add a rounded, solid stroke to make Bowlby One's stems heavier.
            ringPath.reset()
            strokePaint.getFillPath(letterPath, ringPath)
            letterPath.op(ringPath, Path.Op.UNION)
            wordPath.addPath(letterPath)

            x += HORIZONTAL_GLYPH_SCALE * glyphPaint.measureText(character) +
                    advanceGap
            index++
        }

        wordPath.computeBounds(sourceWordBounds, true)
        inkWidth = sourceWordBounds.width()
        inkHeight = sourceWordBounds.height()
    }

    private fun loadDisplayTypeface(context: Context): Typeface {
        return try {
            Typeface.createFromAsset(
                context.assets,
                FONT_ASSET_PATH
            )
        } catch (_: Exception) {
            Typeface.create("sans-serif-black", Typeface.NORMAL)
        }
    }

    override fun onSizeChanged(
        width: Int,
        height: Int,
        oldWidth: Int,
        oldHeight: Int
    ) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        panelPathsReady = false

        if (width <= 0 || height <= 0 || inkWidth <= 0f || inkHeight <= 0f) {
            return
        }

        buildPanelWordPaths(width.toFloat())
        buildPanelSourceQuad(width.toFloat())
        panelPathsReady = true
    }

    private fun buildPanelWordPaths(screenWidth: Float) {
        val targetLongSide = 2f * SplashDrumProjection.HH * screenWidth
        val uniformScale = targetLongSide / inkWidth

        // Even k: counter-clockwise, so the word reads bottom-to-top.
        buildOrientedWordPath(
            rotationDegrees = -90f,
            outputPath = counterClockwiseWordPath,
            uniformScale = uniformScale
        )

        // Odd k: clockwise, so the word reads top-to-bottom.
        buildOrientedWordPath(
            rotationDegrees = 90f,
            outputPath = clockwiseWordPath,
            uniformScale = uniformScale
        )
    }

    private fun buildOrientedWordPath(
        rotationDegrees: Float,
        outputPath: Path,
        uniformScale: Float
    ) {
        outputPath.reset()

        transformMatrix.setRotate(
            rotationDegrees,
            sourceWordBounds.centerX(),
            sourceWordBounds.centerY()
        )
        wordPath.transform(transformMatrix, outputPath)

        outputPath.computeBounds(rotatedWordBounds, true)

        transformMatrix.setScale(
            uniformScale,
            uniformScale,
            rotatedWordBounds.centerX(),
            rotatedWordBounds.centerY()
        )
        outputPath.transform(transformMatrix)

        outputPath.computeBounds(rotatedWordBounds, true)
        outputPath.offset(
            -rotatedWordBounds.centerX(),
            -rotatedWordBounds.centerY()
        )
    }

    private fun buildPanelSourceQuad(screenWidth: Float) {
        val halfWidth = SplashDrumProjection.HW * screenWidth
        val halfHeight = SplashDrumProjection.HH * screenWidth

        // TL, TR, BR, BL in the panel's local coordinate system (y down).
        panelSourceQuad[0] = -halfWidth
        panelSourceQuad[1] = -halfHeight
        panelSourceQuad[2] = halfWidth
        panelSourceQuad[3] = -halfHeight
        panelSourceQuad[4] = halfWidth
        panelSourceQuad[5] = halfHeight
        panelSourceQuad[6] = -halfWidth
        panelSourceQuad[7] = halfHeight
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (!panelPathsReady || width <= 0 || height <= 0) return

        SplashDrumProjection.project(
            phiDegrees = currentPhi,
            zoom = currentZoom,
            screenWidth = width.toFloat(),
            screenHeight = height.toFloat(),
            inkWidth = inkWidth,
            inkHeight = inkHeight,
            output = projection
        )

        // Sort panel indices farthest-first (smallest centre Z2 first).
        var orderedCount = 0
        var slot = 0
        while (slot < SplashDrumProjection.PANEL_COUNT) {
            if (projection.visible[slot]) {
                drawOrder[orderedCount] = slot
                orderedCount++
            }
            slot++
        }

        var i = 1
        while (i < orderedCount) {
            val current = drawOrder[i]
            val currentDepth = projection.centerDepths[current]
            var j = i - 1

            while (
                j >= 0 &&
                projection.centerDepths[drawOrder[j]] > currentDepth
            ) {
                drawOrder[j + 1] = drawOrder[j]
                j--
            }

            drawOrder[j + 1] = current
            i++
        }

        var orderIndex = 0
        while (orderIndex < orderedCount) {
            drawPanel(canvas, drawOrder[orderIndex])
            orderIndex++
        }
    }

    private fun drawPanel(canvas: Canvas, slot: Int) {
        val k = SplashDrumProjection.FIRST_PANEL_INDEX + slot
        val wordForPanel = if (k % 2 == 0) {
            counterClockwiseWordPath
        } else {
            clockwiseWordPath
        }

        val destinationOffset = slot * 8
        if (
            !transformMatrix.setPolyToPoly(
                panelSourceQuad,
                0,
                projection.corners,
                destinationOffset,
                4
            )
        ) return

        val saveCount = canvas.save()
        canvas.concat(transformMatrix)
        canvas.drawPath(wordForPanel, textPaint)
        canvas.restoreToCount(saveCount)
    }
}
