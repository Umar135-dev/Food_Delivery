package com.example.menu_app.views

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SplashDrumProjectionTest {

    private data class ExpectedPanel(
        val k: Int,
        val minXPercent: Float,
        val maxXPercent: Float
    )

    private data class Sample(
        val s: Float,
        val phi: Float,
        val zoom: Float,
        val panels: List<ExpectedPanel>
    )

    @Test
    fun measuredPanelRangesMatchThe20By9AcceptanceTable() {
        val samples = listOf(
            Sample(
                s = 160f,
                phi = 0f,
                zoom = 1f,
                panels = listOf(
                    ExpectedPanel(-1, 8.5f, 23.0f),
                    ExpectedPanel(0, 38.8f, 61.2f),
                    ExpectedPanel(1, 77.0f, 91.5f)
                )
            ),
            Sample(
                s = 680f,
                phi = 11.44f,
                zoom = 1f,
                panels = listOf(
                    ExpectedPanel(-2, 8.2f, 17.7f),
                    ExpectedPanel(-1, 11.7f, 29.9f),
                    ExpectedPanel(0, 51.7f, 73.3f),
                    ExpectedPanel(1, 81.7f, 92.0f)
                )
            ),
            Sample(
                s = 940f,
                phi = 17.16f,
                zoom = 1f,
                panels = listOf(
                    ExpectedPanel(-2, 7.9f, 16.7f),
                    ExpectedPanel(-1, 14.4f, 34.2f),
                    ExpectedPanel(0, 56.9f, 78.4f),
                    ExpectedPanel(1, 83.1f, 91.5f)
                )
            ),
            Sample(
                s = 1_100f,
                phi = 23.1f,
                zoom = 1.0297819f,
                panels = listOf(
                    ExpectedPanel(-2, 6.9f, 15.1f),
                    ExpectedPanel(-1, 17.1f, 38.7f),
                    ExpectedPanel(0, 62.4f, 83.7f),
                    ExpectedPanel(1, 85.0f, 93.2f)
                )
            ),
            Sample(
                s = 1_260f,
                phi = 38.78f,
                zoom = 1.2569706f,
                panels = listOf(
                    ExpectedPanel(-2, -2.9f, 12.5f),
                    ExpectedPanel(-1, 27.3f, 55.0f),
                    ExpectedPanel(0, 79.6f, 100.5f),
                    ExpectedPanel(1, 89.2f, 101.8f)
                )
            )
        )

        val width = 1_000f
        val height = width * 20f / 9f
        val output = SplashProjectionBuffer()

        for (sample in samples) {
            SplashDrumProjection.project(
                phiDegrees = sample.phi,
                zoom = sample.zoom,
                screenWidth = width,
                screenHeight = height,
                inkWidth = 600f,
                inkHeight = 100f,
                output = output
            )

            for (expected in sample.panels) {
                val slot = expected.k - SplashDrumProjection.FIRST_PANEL_INDEX
                assertTrue("S=${sample.s}, k=${expected.k} should be visible", output.visible[slot])

                val offset = slot * 8
                var minX = Float.POSITIVE_INFINITY
                var maxX = Float.NEGATIVE_INFINITY
                var corner = 0

                while (corner < 4) {
                    val x = output.corners[offset + corner * 2] / width * 100f
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    corner++
                }

                // The requested acceptance tolerance is one percentage point.
                assertEquals("S=${sample.s}, k=${expected.k}, minX", expected.minXPercent, minX, 1f)
                assertEquals("S=${sample.s}, k=${expected.k}, maxX", expected.maxXPercent, maxX, 1f)
            }
        }
    }

    @Test
    fun centerPanelHasMeasuredVerticalExtentAtFaceOnPose() {
        val width = 1_000f
        val height = width * 20f / 9f
        val output = SplashProjectionBuffer()

        SplashDrumProjection.project(
            phiDegrees = 0f,
            zoom = 1f,
            screenWidth = width,
            screenHeight = height,
            inkWidth = 600f,
            inkHeight = 100f,
            output = output
        )

        val centerSlot = -SplashDrumProjection.FIRST_PANEL_INDEX
        val offset = centerSlot * 8
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var corner = 0

        while (corner < 4) {
            val y = output.corners[offset + corner * 2 + 1] / height * 100f
            if (y < minY) minY = y
            if (y > maxY) maxY = y
            corner++
        }

        assertEquals(22.5f, minY, 0.2f)
        assertEquals(73.6f, maxY, 0.2f)
    }
}