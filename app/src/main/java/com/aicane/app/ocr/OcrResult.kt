package com.aicane.app.ocr

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** `ac220004`의 UTF-8 JSON. 없는 필드는 일치로 판정되지 않는 값을 기본값으로 둔다. */
@Serializable
data class OcrResult(
    val id: String = "",
    val seq: Int = 0,
    val state: String = "",
    val text: String = "",
    val confidence: Double = 0.0,
    val truncated: Boolean = true,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** 잘렸거나 JSON이 아니면 null. */
        fun parse(raw: String): OcrResult? =
            runCatching { json.decodeFromString<OcrResult>(raw.trim { it.isWhitespace() || it == '\u0000' }) }
                .getOrNull()
    }
}
