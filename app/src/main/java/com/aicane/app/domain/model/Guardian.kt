package com.aicane.app.domain.model

data class Guardian(
    val guardianId: String,
    val name: String,
    /** SOS 알림 메일 수신 주소. 2026-12-21 이전에 이메일 없이 등록된 보호자만 null. */
    val email: String? = null,
)
