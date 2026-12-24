package com.aicane.app.ocr

import java.text.Normalizer

/** 간판 문구 비교 규칙. 등록한 문구와 OCR 결과에 똑같이 적용한다. */
object SignText {
    private const val MIN_LENGTH = 2

    /** NFKC → 소문자 → 한글 완성형 · a–z · 0–9만 유지. */
    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKC)
            .lowercase()
            .filter { it in '가'..'힣' || it in 'a'..'z' || it in '0'..'9' }

    fun isUsable(text: String): Boolean = normalize(text).length >= MIN_LENGTH
}
