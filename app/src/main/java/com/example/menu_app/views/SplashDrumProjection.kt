package com.example.menu_app.views

import kotlin.math.cos
import kotlin.math.sin

/** Reusable output storage. Allocate once per SplashDrumView, never per frame. */
class SplashProjectionBuffer {
    val corners: FloatArray = FloatArray(SplashDrumProjection.PANEL_COUNT * 8)
    val centerDepths: FloatArray = FloatArray(SplashDrumProjection.PANEL_COUNT)
    val visible: BooleanArray = BooleanArray(SplashDrumProjection.PANEL_COUNT)

    var visibleCount: Int = 0
        internal set

    /** Uniform scale that makes the word's long side exactly 2 * HH * W. */
    var wordScale: Float = 0f
        internal set

    /** Resulting short-side width after applying wordScale. */
    var scaledWordShortSide: Float = 0f
        internal set
}

/** Pure Kotlin 3D cylinder projection; this file has no Android dependencies. */
object SplashDrumProjection {

    // Eight physical faces: k=-4 is the rear face; the measured front set is k=-3..3.
    const val PANEL_COUNT = 8
    const val FIRST_PANEL_INDEX = -4
    const val PANEL_ANGLE_STEP_DEGREES = 45f

    // All geometry is expressed in units of screen width W.
    const val R = 0.34f
    const val D = 0.81f
    const val TILT_DEGREES = 11f
    const val HW = 0.057f
    const val HH = 0.343f

    const val CENTER_X_RATIO = 0.5f
    const val CENTER_Y_RATIO = 0.466f
    const val FRONT_FACE_COS_LIMIT = 0.02f

    private const val DEGREES_TO_RADIANS = Math.PI.toFloat() / 180f
    private val tiltRadians = TILT_DEGREES * DEGREES_TO_RADIANS
    private val cosTilt = cos(tiltRadians)
    private val sinTilt = sin(tiltRadians)

    /**
     * Projects the eight physical panel indices k=-4..3 into TL, TR, BR, BL screen coordinates.
     *
     * Inputs are phi in degrees, zoom, screen W/H in pixels, and the built
     * word's ink bounds. Output arrays are owned by [output] and reused.
     * Returns the number of front-facing panels.
     */
    fun project(
        phiDegrees: Float,
        zoom: Float,
        screenWidth: Float,
        screenHeight: Float,
        inkWidth: Float,
        inkHeight: Float,
        output: SplashProjectionBuffer
    ): Int {
        output.visibleCount = 0
        output.wordScale = if (inkWidth > 0f && screenWidth > 0f) {
            (2f * HH * screenWidth) / inkWidth
        } else {
            0f
        }
        output.scaledWordShortSide = inkHeight * output.wordScale

        if (screenWidth <= 0f || screenHeight <= 0f) return 0

        val cx = CENTER_X_RATIO * screenWidth
        val cy = CENTER_Y_RATIO * screenHeight
        var slot = 0

        while (slot < PANEL_COUNT) {
            output.visible[slot] = false
            output.centerDepths[slot] = 0f

            val k = FIRST_PANEL_INDEX + slot
            val angle = (phiDegrees + PANEL_ANGLE_STEP_DEGREES * k) *
                    DEGREES_TO_RADIANS
            val cosA = cos(angle)

            if (cosA > FRONT_FACE_COS_LIMIT) {
                val sinA = sin(angle)
                val centerDepth = R * cosA * cosTilt
                output.centerDepths[slot] = centerDepth
                output.visible[slot] = true
                output.visibleCount++

                var corner = 0
                while (corner < 4) {
                    // TL(-1,+1), TR(+1,+1), BR(+1,-1), BL(-1,-1).
                    val sx = if (corner == 0 || corner == 3) -1f else 1f
                    val sy = if (corner < 2) 1f else -1f

                    val px = R * sinA + sx * HW * cosA
                    val py = sy * HH
                    val pz = R * cosA - sx * HW * sinA

                    val y2 = py * cosTilt - pz * sinTilt
                    val z2 = py * sinTilt + pz * cosTilt
                    val perspective = D / (D - z2)

                    val destination = slot * 8 + corner * 2
                    output.corners[destination] =
                        cx + zoom * perspective * px * screenWidth
                    output.corners[destination + 1] =
                        cy - zoom * perspective * y2 * screenWidth

                    corner++
                }
            }

            slot++
        }

        return output.visibleCount
    }
}
