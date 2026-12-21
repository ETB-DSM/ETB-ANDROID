package com.aicane.app.domain.model

data class Guardian(
    val guardianId: String,
    val name: String,
    /** SOS 알림 메일 수신 주소. 2026-12-21 이전에 이메일 없이 등록된 보호자만 null. */
    val email: String? = null,
    /** 인증 코드로 확인된 이메일인지. false면 SOS 메일을 받지 못한다. */
    val emailVerified: Boolean = false,
)
