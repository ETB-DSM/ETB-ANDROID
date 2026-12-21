package com.aicane.app.data.repository

import com.aicane.app.domain.model.GuardianErrorKind
import org.junit.Assert.assertEquals
import org.junit.Test

class GuardianErrorParseTest {
    private fun body(code: String) = """{"message":"x","errorCode":"$code"}"""

    @Test fun selfEmail() = assertEquals(GuardianErrorKind.SelfEmail, parseGuardianError(400, body("GUARDIAN_EMAIL_IS_SELF")))
    @Test fun invalidCode() = assertEquals(GuardianErrorKind.InvalidCode, parseGuardianError(400, body("INVALID_VERIFY_CODE")))
    @Test fun duplicate() = assertEquals(GuardianErrorKind.Duplicate, parseGuardianError(409, body("GUARDIAN_EMAIL_DUPLICATE")))
    @Test fun limit() = assertEquals(GuardianErrorKind.LimitExceeded, parseGuardianError(409, body("GUARDIAN_LIMIT_EXCEEDED")))
    @Test fun tooManyByCode() = assertEquals(GuardianErrorKind.TooManyRequests, parseGuardianError(400, body("TOO_MANY_REQUESTS")))
    @Test fun tooManyByStatusWithoutBody() = assertEquals(GuardianErrorKind.TooManyRequests, parseGuardianError(429, null))
    @Test fun unknownCode() = assertEquals(GuardianErrorKind.Other, parseGuardianError(400, body("INVALID_REQUEST")))
    @Test fun noBody() = assertEquals(GuardianErrorKind.Other, parseGuardianError(500, null))
    @Test fun brokenJson() = assertEquals(GuardianErrorKind.Other, parseGuardianError(502, "<html>Bad Gateway</html>"))
    @Test fun noErrorCodeField() = assertEquals(GuardianErrorKind.Other, parseGuardianError(400, """{"message":"x"}"""))
}
