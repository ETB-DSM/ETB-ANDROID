package com.aicane.app

import com.aicane.app.domain.model.Guardian
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SosResultMessageTest {
    private val verified = Guardian("1", "a", "a@example.com", true)

    @Test
    fun `메일을 받을 보호자가 없으면 그렇게 알린다`() {
        val message = sosRecordedMessage(Result.success(listOf(verified.copy(emailVerified = false))))
        assertTrue(message.contains("보호자가 없어"))
    }

    @Test
    fun `보호자가 있으면 발송 요청 성공, 확인 실패면 단정하지 않는다`() {
        assertTrue(sosRecordedMessage(Result.success(listOf(verified))).contains("발송을 요청"))
        assertTrue(sosRecordedMessage(Result.failure(IOException())).contains("확인하지 못했"))
    }

    @Test
    fun `네트워크 오류를 구분한다`() {
        assertEquals("네트워크 오류로 SOS 기록 여부를 확인할 수 없습니다.", sosFailureMessage(IOException()))
        assertEquals("서버 기록 여부를 확인할 수 없습니다.", sosFailureMessage(IllegalStateException()))
    }
}
