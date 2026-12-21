package com.aicane.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardianErrorMessageTest {
    @Test fun everyKindHasMessage() =
        GuardianErrorKind.entries.forEach { assertTrue(it.name, guardianErrorMessage(it).isNotBlank()) }

    @Test fun exceptionCarriesMessage() =
        assertEquals(guardianErrorMessage(GuardianErrorKind.SelfEmail), GuardianException(GuardianErrorKind.SelfEmail).message)
}
