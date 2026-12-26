package com.example.studymask

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationSettingsTest {

    @Test
    fun defaultsAreAlreadySafe() {
        val defaults = AutomationSettings()
        assertEquals(defaults, defaults.normalized())
    }

    @Test
    fun unsafeValuesAreClamped() {
        val normalized = AutomationSettings(
            intervalSeconds = 0,
            initialDelaySeconds = -5,
            centerXPercent = 95,
            centerYPercent = 10,
            distancePercent = 99,
            swipeDurationMs = 50,
            pauseBetweenSwipesMs = -2,
            settleDelayMs = 5_000,
        ).normalized()

        assertEquals(1, normalized.intervalSeconds)
        assertEquals(0, normalized.initialDelaySeconds)
        assertEquals(90, normalized.centerXPercent)
        assertEquals(20, normalized.centerYPercent)
        assertEquals(30, normalized.distancePercent)
        assertEquals(100, normalized.swipeDurationMs)
        assertEquals(0, normalized.pauseBetweenSwipesMs)
        assertEquals(2_000, normalized.settleDelayMs)
    }

    @Test
    fun swipePathStaysOnScreenAndReturnsAlongTheSameLine() {
        val geometry = AutomationSettings().swipeGeometry(width = 1440f, height = 3216f)

        assertEquals(720f, geometry.x, 0.01f)
        assertEquals(1479.36f, geometry.upperY, 0.01f)
        assertEquals(2251.2f, geometry.lowerY, 0.01f)
        assertTrue(geometry.upperY > 0f)
        assertTrue(geometry.lowerY < 3216f)
        assertTrue(geometry.lowerY > geometry.upperY)
    }

    @Test
    fun extremeCenterAndDistanceRemainInsideTheScreen() {
        listOf(20, 50, 80).forEach { centerY ->
            val safe = AutomationSettings(
                centerYPercent = centerY,
                distancePercent = 100,
            ).normalized()
            val geometry = safe.swipeGeometry(width = 1440f, height = 3216f)
            assertTrue("centerY=$centerY upperY=${geometry.upperY}", geometry.upperY >= 0f)
            assertTrue("centerY=$centerY lowerY=${geometry.lowerY}", geometry.lowerY <= 3216f)
        }
    }
}
