package com.example.menu_app.views

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class SplashDrumProjectionTest {

    /** Left and right edge of a column on screen, in window widths. */
    private data class Edges(val column: Int, val left: Float, val right: Float)

    @Test
    fun drumReproducesTheColumnEdgesMeasuredInTheReference() {
        // Reference frames at 4.091, 4.365 and 4.848 s, with the size of the reference word.
        val measured = mapOf(
            -0.9f to listOf(0.069f, 0.250f, 0.340f, 0.639f, 0.736f, 0.927f),
            6.0f to listOf(0.083f, 0.302f, 0.424f, 0.719f, 0.774f, 0.931f),
            13.5f to listOf(0.111f, 0.365f, 0.517f, 0.795f, 0.809f, 0.931f)
        )
        for ((phase, expected) in measured) {
            val actual = columns(phase, 1f, 0.284f, 0.864f).flatMap { listOf(it.left, it.right) }
            assertEquals(expected.size, actual.size)
            expected.zip(actual).forEach { (e, a) -> assertEquals("Phase $phase", e, a, 0.02f) }
        }
    }

    @Test
    fun threeCompleteWordsFaceTheViewerNearTheFrontPose() {
        for (phase in -10..11) {
            for (cap in listOf(0.24f, 0.255f, 0.295f)) {
                val visible = columns(phase.toFloat(), 1f, cap, cap * 5f)
                assertEquals("Phase $phase", listOf(-1, 0, 1), visible.map { it.column })
                assertTrue(visible.all { it.left > 0f && it.right < 1f })
            }
        }
    }

    @Test
    fun neverMoreThanThreeWordsAndNeighboursAlternate() {
        for (phase in 0..90) {
            val visible = columns(phase.toFloat(), 1f, 0.255f, 1.275f)
            assertTrue("${visible.size} words at $phase", visible.size in 2..3)
            val directions = visible.map { SplashDrumProjection.readsUpward(it.column) }
            assertTrue("Phase $phase", directions.zipWithNext().all { (a, b) -> a != b })
        }
    }

    @Test
    fun frontColumnIsTheDarkestAndSidesGetLighter() {
        assertEquals(0f, SplashDrumProjection.sideAmount(0f), 0f)
        assertTrue(SplashDrumProjection.sideAmount(40f) > SplashDrumProjection.sideAmount(10f))
        assertEquals(1f, SplashDrumProjection.sideAmount(70f), 0f)
    }

    @Test
    fun capHeightShrinksToFitButStaysWithinLimits() {
        // A short word keeps the full size, a long one stops at the minimum.
        assertEquals(295f, SplashDrumProjection.capHeight(1_000f, 2_000f, 3f), 0.01f)
        assertEquals(280f, SplashDrumProjection.capHeight(1_000f, 2_000f, 4f), 0.01f)
        assertEquals(240f, SplashDrumProjection.capHeight(1_000f, 2_000f, 6f), 0.01f)
    }

    /** The same rotate, tilt and perspective steps that the view gives to Camera. */
    private fun columns(phase: Float, scale: Float, cap: Float, length: Float): List<Edges> {
        val tilt = Math.toRadians(SplashDrumProjection.TILT_DEGREES.toDouble())
        val halfWidth = cap / 2f * SplashDrumProjection.frontSizeToDrumSize
        val halfLength = length / 2f * SplashDrumProjection.frontSizeToDrumSize
        val last = SplashDrumProjection.LAST_COLUMN

        return (-last..last).mapNotNull { column ->
            val degrees = SplashDrumProjection.columnAngleDegrees(phase, column)
            if (!SplashDrumProjection.isVisible(degrees)) return@mapNotNull null
            val angle = Math.toRadians(degrees.toDouble())
            val xs = listOf(-1, 1).flatMap { side ->
                listOf(-1, 1).map { end ->
                    val x = SplashDrumProjection.RADIUS_RATIO * sin(angle) +
                            side * halfWidth * cos(angle)
                    val z = SplashDrumProjection.RADIUS_RATIO * cos(angle) -
                            side * halfWidth * sin(angle)
                    val depth = end * halfLength * sin(tilt) + z * cos(tilt)
                    val camera = SplashDrumProjection.CAMERA_DISTANCE_RATIO
                    (0.5 + scale * x * camera / (camera - depth)).toFloat()
                }
            }
            Edges(column, xs.min(), xs.max())
                .takeIf { it.right > 0f && it.left < 1f }
        }
    }
}
