package com.aicane.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SosAlertTest {
    @Test
    fun `처리가 끝난 알림은 새 충격으로 바뀐다`() {
        assertTrue(canReplaceAlert(alert = "FALL:a", result = "SOS를 기록했습니다.", busy = false))
        assertTrue(canReplaceAlert(alert = "", result = "", busy = false))
        assertTrue(canReplaceAlert(alert = "TEST:a", result = "", busy = false))
    }

    @Test
    fun `확인 중이거나 전송 중인 충격은 새 충격으로 바뀌지 않는다`() {
        assertFalse(canReplaceAlert(alert = "FALL:a", result = "", busy = false))
        assertFalse(canReplaceAlert(alert = "FALL:a", result = "", busy = true))
    }

    @Test
    fun `연습 신호 알림은 기록한다고 말하지 않는다`() {
        val text = sosPromptText(test = true, seconds = 20)
        assertEquals("연습 신호입니다. 위치 조회나 외부 전송은 없습니다.", text)
    }

    @Test
    fun `충격 알림은 자동 기록까지 남은 시간을 알린다`() {
        assertEquals("도움이 필요하신가요? 5초 뒤 자동으로 기록합니다.", sosPromptText(test = false, seconds = 5))
        assertEquals("도움이 필요하신가요?", sosPromptText(test = false, seconds = 0))
    }
}
