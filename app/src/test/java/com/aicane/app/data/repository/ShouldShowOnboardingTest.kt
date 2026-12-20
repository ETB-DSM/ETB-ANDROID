package com.aicane.app.data.repository

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShouldShowOnboardingTest {
    private val fail = Result.failure<Int>(RuntimeException())

    @Test fun newUser() = assertTrue(shouldShowOnboarding(Result.success(0), Result.success(0)))
    @Test fun hasGuardian() = assertFalse(shouldShowOnboarding(Result.success(1), Result.success(0)))
    @Test fun hasDestination() = assertFalse(shouldShowOnboarding(Result.success(0), Result.success(2)))
    @Test fun oneFailedOtherEmpty() = assertTrue(shouldShowOnboarding(fail, Result.success(0)))
    @Test fun oneFailedOtherHasData() = assertFalse(shouldShowOnboarding(Result.success(1), fail))
    @Test fun bothFailed() = assertFalse(shouldShowOnboarding(fail, fail))
}
