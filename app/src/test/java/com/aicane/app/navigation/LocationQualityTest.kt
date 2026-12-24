package com.aicane.app.navigation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationQualityTest {
    @Test
    fun `최신이고 정확한 위치만 쓴다`() {
        assertTrue(LocationQuality.isValid(ageMs = 10_000, accuracyM = 30f))
        assertFalse(LocationQuality.isValid(ageMs = 10_001, accuracyM = 5f))
        assertFalse(LocationQuality.isValid(ageMs = 0, accuracyM = 30.1f))
        assertFalse(LocationQuality.isValid(ageMs = 0, accuracyM = null))
    }
}
