package com.aicane.app.data.local

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Base64

/**
 * JWT의 `sub`(사용자 ID)를 서명 검증 없이 읽는다. 계정 구분(온보딩 완료 표시, SOS 계정 변경 검사) 용도로만 쓴다.
 * 형식이 잘못됐으면 null.
 */
internal fun jwtSubject(token: String?): String? = runCatching {
    val payload = token?.split('.')?.getOrNull(1) ?: return null
    val json = String(Base64.getUrlDecoder().decode(payload.trimEnd('=')), Charsets.UTF_8)
    Json.parseToJsonElement(json).jsonObject["sub"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
}.getOrNull()
