package com.aicane.app.domain.validation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfEmailTest {
    @Test fun same() = assertTrue(isSelfEmail("me@x.com", "me@x.com"))
    @Test fun ignoresCase() = assertTrue(isSelfEmail("Me@X.Com", "me@x.com"))
    @Test fun ignoresSpaces() = assertTrue(isSelfEmail("  me@x.com ", " me@x.com"))
    @Test fun different() = assertFalse(isSelfEmail("mom@x.com", "me@x.com"))
    @Test fun unknownAccountEmail() = assertFalse(isSelfEmail("me@x.com", ""))
}
