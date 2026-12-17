package com.aicane.app.domain.model

data class Guardian(
    val guardianId: String,
    val name: String,
    val phone: String,
    /** SOS 알림 메일 수신 주소. 없으면 null. */
    val email: String? = null,
)
