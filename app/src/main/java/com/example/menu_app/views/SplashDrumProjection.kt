package com.example.menu_app.views

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Geometry of the splash drum: a cylinder seen slightly from above.
 *
 * Radius, camera distance and tilt were fitted to the column edges measured in the reference
 * video, within about 0.5% of the screen width. The gaps between the columns follow from them.
 * Pure Kotlin, so it can be unit tested. Lengths are fractions of the window size.
 */
object SplashDrumProjection {

    const val COLUMN_STEP_DEGREES = 40f

    /**
     * Columns are numbered from the front, -4..4. Nine is odd, so two neighbours must share a
     * reading direction. This numbering puts that pair at the back of the drum, out of sight.
     */
    const val LAST_COLUMN = 4

    /** Fractions of the window width. The camera distance is measured from the drum's axis. */
    const val RADIUS_RATIO = 0.342f
    const val CAMERA_DISTANCE_RATIO = 0.748f
    const val TILT_DEGREES = 13f

    /** Front-column cap height, as a fraction of the window width. */
    const val CAP_HEIGHT_RATIO = 0.295f
    const val MIN_CAP_HEIGHT_RATIO = 0.24f

    /** Longest allowed column and the vertical centre of the band, as fractions of the height. */
    const val MAX_COLUMN_LENGTH_RATIO = 0.56f
    const val BAND_CENTER_Y_RATIO = 0.466f

    private const val DEGREES_TO_RADIANS = (Math.PI / 180.0).toFloat()
    private val cosTilt = cos(TILT_DEGREES * DEGREES_TO_RADIANS)
    private val sinTilt = sin(TILT_DEGREES * DEGREES_TO_RADIANS)

    /**
     * Columns are drawn up to 60 degrees from the front, just before they are edge-on to the
     * camera at 62. That arc is three column steps wide, so a word arrives on one side at the
     * moment another leaves on the other side, and there are never more than three.
     */
    private const val VISIBLE_HALF_ARC_DEGREES = 1.5f * COLUMN_STEP_DEGREES
    private val visibleCosLimit = cos(VISIBLE_HALF_ARC_DEGREES * DEGREES_TO_RADIANS)

    /** Size on the drum divided by size on screen, for the column that faces the camera. */
    val frontSizeToDrumSize = 1f - RADIUS_RATIO * cosTilt / CAMERA_DISTANCE_RATIO

    /** How far below the drum's axis point the front column is centred, in window widths. */
    val frontCenterOffset = RADIUS_RATIO * sinTilt / frontSizeToDrumSize

    fun columnAngleDegrees(phaseDegrees: Float, column: Int): Float =
        phaseDegrees + column * COLUMN_STEP_DEGREES

    fun isVisible(angleDegrees: Float): Boolean =
        cos(angleDegrees * DEGREES_TO_RADIANS) > visibleCosLimit

    /** 0 for the column facing the camera, 1 for one that is about to turn out of sight. */
    fun sideAmount(angleDegrees: Float): Float {
        val facing = cos(angleDegrees * DEGREES_TO_RADIANS)
        return ((1f - facing) / (1f - visibleCosLimit)).coerceIn(0f, 1f)
    }

    /** Neighbouring columns read in opposite directions. The front one reads bottom to top. */
    fun readsUpward(column: Int): Boolean = abs(column) % 2 == 0

    /**
     * Cap height of the front column in pixels. It starts at [CAP_HEIGHT_RATIO] of the width and
     * shrinks until the word fits [MAX_COLUMN_LENGTH_RATIO] of the height, but never below
     * [MIN_CAP_HEIGHT_RATIO].
     *
     * @param lengthPerCapHeight word length divided by cap height, for the font in use
     */
    fun capHeight(width: Float, height: Float, lengthPerCapHeight: Float): Float {
        val fitted = MAX_COLUMN_LENGTH_RATIO * height / lengthPerCapHeight
        return fitted.coerceIn(MIN_CAP_HEIGHT_RATIO * width, CAP_HEIGHT_RATIO * width)
    }
}
