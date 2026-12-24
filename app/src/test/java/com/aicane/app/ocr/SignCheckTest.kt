package com.aicane.app.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SignCheckTest {
    private var issued = 0
    private fun check(target: String = "대전역") = SignCheck(target) { "0000000${++issued}" }

    private fun result(
        seq: Int, text: String = "대전역", id: String = "00000001", state: String = "result",
        confidence: Double = 0.9, truncated: Boolean = false,
    ) = OcrResult(id, seq, state, text, confidence, truncated)

    private fun started(target: String = "대전역") = check(target).also { it.onFix(20.0, true, 0) }

    private fun List<SignEffect>.writes() = filterIsInstance<SignEffect.Write>().map { it.command }
    private fun List<SignEffect>.says() = filterIsInstance<SignEffect.Say>().map { it.message }

    @Test
    fun `30m 이내 첫 진입에만 자동 요청하고 음성으로 알린다`() {
        val check = check()
        assertTrue(check.onFix(31.0, true, 0).isEmpty())
        val first = check.onFix(30.0, true, 1_000)
        assertEquals(listOf("OCR:00000001"), first.writes())
        assertEquals(listOf("목적지 근처입니다. 간판을 확인합니다."), first.says())
        assertEquals(SignState.Scanning, check.state)
        assertTrue(check.onFix(10.0, true, 2_000).isEmpty())
    }

    @Test
    fun `지팡이가 준비되지 않았으면 준비된 뒤의 진입에서 요청한다`() {
        val check = check()
        assertTrue(check.onFix(20.0, false, 0).isEmpty())
        assertEquals(listOf("OCR:00000001"), check.onFix(20.0, true, 1_000).writes())
    }

    @Test
    fun `쓸 수 없는 문구면 요청하지 않는다`() {
        val check = check("역")
        assertEquals(SignState.Unavailable, check.state)
        assertTrue(check.onFix(5.0, true, 0).isEmpty())
        assertTrue(check.retry(true, 5_000).isEmpty())
    }

    @Test
    fun `연속 seq 두 번 일치하면 HIT를 한 번만 보낸다`() {
        val check = started()
        assertTrue(check.onResult(result(1), 4_000).isEmpty())
        val hit = check.onResult(result(2, text = "대전 역!"), 8_000)
        assertEquals(listOf("HIT:00000001"), hit.writes())
        assertEquals(listOf("목적지 간판과 같은 글자를 찾았습니다. 입구를 확인하세요."), hit.says())
        assertEquals(SignState.Matched, check.state)
        assertTrue(check.onResult(result(3), 9_000).isEmpty())
    }

    @Test
    fun `같은 seq를 여러 번 읽어도 한 번만 센다`() {
        val check = started()
        check.onResult(result(1), 4_000)
        assertTrue(check.onResult(result(1), 5_000).isEmpty())
        assertEquals(SignState.Scanning, check.state)
    }

    @Test
    fun `번호가 건너뛰면 새 결과부터 다시 센다`() {
        val check = started()
        check.onResult(result(1), 4_000)
        assertTrue(check.onResult(result(3), 12_000).isEmpty())
        assertEquals(listOf("HIT:00000001"), check.onResult(result(4), 16_000).writes())
    }

    @Test
    fun `불일치 오류 낮은 신뢰도 잘림은 집계를 초기화한다`() {
        val breakers = listOf(
            result(2, text = "대전역점"),
            result(2, confidence = 0.79),
            result(2, truncated = true),
            result(2, state = "empty"),
            result(2, state = "error"),
            result(2, state = "stale"),
        )
        for (breaker in breakers) {
            issued = 0
            val check = started()
            check.onResult(result(1), 4_000)
            assertTrue(check.onResult(breaker, 8_000).isEmpty())
            assertTrue("$breaker", check.onResult(result(3), 12_000).isEmpty())
        }
    }

    @Test
    fun `다른 ID의 늦은 응답은 무시한다`() {
        val check = started()
        check.onResult(result(1), 4_000)
        assertTrue(check.onResult(result(2, id = "ffffffff"), 5_000).isEmpty())
        assertEquals(listOf("HIT:00000001"), check.onResult(result(2), 8_000).writes())
    }

    @Test
    fun `30초가 지나면 끄고 알리며 자동으로 반복하지 않는다`() {
        val check = check()
        check.onFix(20.0, true, 0)
        for (t in 2_000L..28_000L step 2_000) check.onFix(20.0, true, t)
        assertTrue(check.onTick(29_999).isEmpty())
        val end = check.onTick(30_000)
        assertEquals(listOf("OCR_OFF"), end.writes())
        assertEquals(listOf("간판을 확인하지 못했습니다. 다시 시도할 수 있습니다."), end.says())
        assertEquals(SignState.NotFound, check.state)
        assertTrue(check.onFix(20.0, true, 31_000).isEmpty())
    }

    @Test
    fun `수동 재시도는 새 ID로 시작하고 조건을 다시 확인한다`() {
        val check = started()
        check.interrupt("x", true)
        assertEquals(listOf("OCR:00000002"), check.retry(true, 5_000).writes())
        check.interrupt("x", true)
        // 지팡이 미연결
        assertTrue(check.retry(false, 10_000).writes().isEmpty())
        // 마지막 위치가 30m 밖
        check.onFix(100.0, true, 11_000)
        assertTrue(check.retry(true, 12_000).writes().isEmpty())
        // 마지막 위치가 오래됨
        check.onFix(10.0, true, 13_000)
        assertTrue(check.retry(true, 40_000).writes().isEmpty())
    }

    @Test
    fun `1초 안의 새 요청은 보내지 않는다`() {
        val check = started()
        check.interrupt("x", true)
        assertTrue(check.retry(true, 500).writes().isEmpty())
    }

    @Test
    fun `40m 밖으로 나가면 OCR_OFF 하고 결과를 버린다`() {
        val check = started()
        check.onResult(result(1), 4_000)
        assertTrue(check.onFix(39.0, true, 5_000).isEmpty())
        assertEquals(listOf("OCR_OFF"), check.onFix(41.0, true, 6_000).writes())
        assertTrue(check.onResult(result(2), 7_000).isEmpty())
    }

    @Test
    fun `유효 위치가 15초 없으면 중단한다`() {
        val check = started()
        assertTrue(check.onTick(15_000).isEmpty())
        assertEquals(listOf("OCR_OFF"), check.onTick(15_001).writes())
    }

    @Test
    fun `연결이 끊기면 아무것도 쓰지 않고 중단한다`() {
        val check = started()
        assertTrue(check.interrupt("x", false).writes().isEmpty())
        assertEquals(SignState.Interrupted, check.state)
    }

    @Test
    fun `스캔 중이 아닐 때의 중단은 아무것도 하지 않는다`() {
        assertTrue(check().interrupt("x", true).isEmpty())
    }

    @Test
    fun `OCR 요청 쓰기에 실패하면 중단하고 다시 시도할 수 있게 한다`() {
        val check = started()
        assertEquals(listOf("지팡이에 간판 확인 요청을 보내지 못했습니다."), check.onWriteFailed("OCR:00000001").says())
        assertEquals(SignState.Interrupted, check.state)
    }

    @Test
    fun `HIT 쓰기에 실패하면 진동이 안 될 수 있음을 알린다`() {
        val check = started()
        check.onResult(result(1), 4_000)
        check.onResult(result(2), 8_000)
        assertEquals(listOf("지팡이에 진동 요청을 보내지 못했습니다."), check.onWriteFailed("HIT:00000001").says())
        assertEquals(SignState.Matched, check.state)
    }

    @Test
    fun `지난 요청의 쓰기 실패는 무시한다`() {
        val check = started()
        assertTrue(check.onWriteFailed("OCR:ffffffff").isEmpty())
        assertEquals(SignState.Scanning, check.state)
    }
}
