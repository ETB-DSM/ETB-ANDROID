package com.aicane.app.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaneResponseTest {

    @Test
    fun `규격의 응답값을 모두 파싱한다`() {
        assertEquals(CaneResponse.Locked, CaneResponse.parse("LOCKED"))
        assertEquals(CaneResponse.Ready, CaneResponse.parse("READY"))
        assertEquals(CaneResponse.Sent, CaneResponse.parse("SENT"))
        assertEquals(CaneResponse.Play, CaneResponse.parse("PLAY"))
        assertEquals(CaneResponse.Blocked, CaneResponse.parse("BLOCKED"))
        assertEquals(CaneResponse.Busy, CaneResponse.parse("BUSY"))
        assertEquals(CaneResponse.NoMotor, CaneResponse.parse("NO MOTOR"))
        assertEquals(CaneResponse.Stopped, CaneResponse.parse("STOPPED"))
    }

    @Test
    fun `앞뒤 공백 개행 널 문자는 무시한다`() {
        assertEquals(CaneResponse.Ready, CaneResponse.parse(" READY\n"))
        assertEquals(CaneResponse.NoMotor, CaneResponse.parse("NO MOTOR\u0000"))
    }

    @Test
    fun `규격에 없는 값은 Unknown으로 보존한다`() {
        assertEquals(CaneResponse.Unknown("HELLO"), CaneResponse.parse("HELLO"))
        assertEquals(CaneResponse.Unknown("ready"), CaneResponse.parse("ready"))
    }

    @Test
    fun `명령 문자열은 20바이트 이하 영어 대문자다`() {
        CaneCommand.entries.forEach { command ->
            assertTrue(command.wire.toByteArray(Charsets.UTF_8).size <= CaneBleSpec.MAX_PAYLOAD_BYTES)
            assertEquals(command.wire.uppercase(), command.wire)
        }
    }

    @Test
    fun `인증번호는 숫자 8자리만 허용한다`() {
        assertTrue(CaneBleSpec.isValidAuthCode("01234567"))
        assertFalse(CaneBleSpec.isValidAuthCode("1234567"))
        assertFalse(CaneBleSpec.isValidAuthCode("123456789"))
        assertFalse(CaneBleSpec.isValidAuthCode("1234abcd"))
        assertFalse(CaneBleSpec.isValidAuthCode(""))
    }
}
