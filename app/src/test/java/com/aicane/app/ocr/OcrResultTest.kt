package com.aicane.app.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OcrResultTest {
    @Test
    fun `결과 JSON을 읽는다`() {
        val raw = """{"id":"12ab34cd","seq":1,"state":"result","text":"대전역","confidence":0.94,"truncated":false}"""
        assertEquals(OcrResult("12ab34cd", 1, "result", "대전역", 0.94, false), OcrResult.parse(raw))
    }

    @Test
    fun `없는 필드는 일치하지 않는 값으로 채운다`() {
        assertEquals(OcrResult("", 0, "idle", "", 0.0, true), OcrResult.parse("""{"state":"idle"}"""))
    }

    @Test
    fun `잘린 값이나 JSON이 아닌 값은 버린다`() {
        assertNull(OcrResult.parse("""{"id":"12ab34cd","seq":1,"sta"""))
        assertNull(OcrResult.parse("LOCKED"))
    }
}
