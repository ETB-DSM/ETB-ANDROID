package com.aicane.app.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignTextTest {
    @Test
    fun `NFKC 정규화 후 한글 영문 숫자만 남긴다`() {
        assertEquals("대전역abc12", SignText.normalize(" 대전역! ＡＢＣ-１２ "))
        // 조합형 한글은 완성형으로 합쳐지고, 낱자모는 버린다.
        assertEquals("가", SignText.normalize("\u1100\u1161ㅋㅋ"))
    }

    @Test
    fun `두 글자 미만이면 간판 확인에 쓸 수 없다`() {
        assertFalse(SignText.isUsable(""))
        assertFalse(SignText.isUsable("역!!"))
        assertTrue(SignText.isUsable("역 1"))
    }
}
