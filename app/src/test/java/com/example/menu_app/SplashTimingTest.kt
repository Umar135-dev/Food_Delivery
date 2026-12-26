package com.example.menu_app.activities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SplashTimingTest {

    @Test
    fun splashStaysWithinTheRecommendedLength() {
        assertEquals(750L, SplashTiming.TOTAL_MS)
        assertTrue(SplashTiming.TOTAL_MS <= 1_000L)
    }

    @Test
    fun badgeStartsAtTheSystemIconAndComesToRest() {
        assertEquals(0f, SplashTiming.badgeProgress(0f), 0f)
        assertEquals(0.5f, SplashTiming.badgeProgress(225f), 0.001f)
        assertEquals(1f, SplashTiming.badgeProgress(450f), 0f)
    }

    @Test
    fun wordmarkAppearsAfterTheBadgeStartsMoving() {
        assertEquals(0f, SplashTiming.wordProgress(150f), 0f)
        assertEquals(1f, SplashTiming.wordProgress(500f), 0f)
    }

    @Test
    fun movementNeverReverses() {
        for (ms in 1..SplashTiming.TOTAL_MS.toInt()) {
            val now = ms.toFloat()
            assertTrue(SplashTiming.badgeProgress(now) >= SplashTiming.badgeProgress(now - 1f))
            assertTrue(SplashTiming.wordProgress(now) >= SplashTiming.wordProgress(now - 1f))
        }
    }
}
