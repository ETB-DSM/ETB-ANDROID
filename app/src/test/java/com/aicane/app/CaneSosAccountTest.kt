package com.aicane.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaneSosAccountTest {
    @Test fun sameUser() = assertTrue(sameAccount("u1", "u1"))
    @Test fun switchedUser() = assertFalse(sameAccount("u1", "u2"))
    @Test fun loggedOutAfterAlert() = assertFalse(sameAccount("u1", null))
    @Test fun loggedOutAtAlert() = assertFalse(sameAccount(null, null))
}
