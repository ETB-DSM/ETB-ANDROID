package com.aicane.app.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

class JwtSubjectTest {
    private fun jwt(payload: String): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        return enc.encodeToString("""{"alg":"HS256"}""".toByteArray()) + "." +
            enc.encodeToString(payload.toByteArray()) + ".sig"
    }

    @Test fun readsSub() = assertEquals("user-1", jwtSubject(jwt("""{"sub":"user-1","exp":1}""")))
    @Test fun nullToken() = assertNull(jwtSubject(null))
    @Test fun notJwt() = assertNull(jwtSubject("abc"))
    @Test fun badBase64() = assertNull(jwtSubject("a.!!!.c"))
    @Test fun noSub() = assertNull(jwtSubject(jwt("""{"exp":1}""")))
    @Test fun blankSub() = assertNull(jwtSubject(jwt("""{"sub":""}""")))
}
