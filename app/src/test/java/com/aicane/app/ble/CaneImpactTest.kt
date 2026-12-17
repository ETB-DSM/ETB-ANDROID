package com.aicane.app.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CaneImpactTest {

    @Test
    fun `규격의 충격 값을 파싱한다`() {
        assertEquals(CaneImpact.Idle, CaneImpact.parse("IDLE"))
        assertEquals(CaneImpact.Locked, CaneImpact.parse("LOCKED"))
        assertEquals(CaneImpact.Test("0123456789ab"), CaneImpact.parse("TEST:0123456789ab"))
        assertEquals(CaneImpact.Fall("a1b2c3d4e5f6"), CaneImpact.parse("FALL:a1b2c3d4e5f6"))
    }

    @Test
    fun `앞뒤 공백 개행 널 문자는 무시한다`() {
        assertEquals(CaneImpact.Fall("a1b2c3d4e5f6"), CaneImpact.parse("FALL:a1b2c3d4e5f6\u0000"))
        assertEquals(CaneImpact.Idle, CaneImpact.parse(" IDLE\n"))
    }

    @Test
    fun `형식이 맞지 않는 이벤트는 Unknown으로 보존한다`() {
        assertEquals(CaneImpact.Unknown("FALL:ABCDEF123456"), CaneImpact.parse("FALL:ABCDEF123456"))
        assertEquals(CaneImpact.Unknown("FALL:abc"), CaneImpact.parse("FALL:abc"))
        assertEquals(CaneImpact.Unknown("FALL:a1b2c3d4e5f6x"), CaneImpact.parse("FALL:a1b2c3d4e5f6x"))
    }

    @Test
    fun `이벤트 키는 Test와 Fall만 가진다`() {
        assertEquals("FALL:a1b2c3d4e5f6", CaneImpact.Fall("a1b2c3d4e5f6").eventKey)
        assertEquals("TEST:a1b2c3d4e5f6", CaneImpact.Test("a1b2c3d4e5f6").eventKey)
        assertNull(CaneImpact.Idle.eventKey)
        assertNull(CaneImpact.Locked.eventKey)
    }
}
