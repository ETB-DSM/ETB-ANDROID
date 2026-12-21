package com.aicane.app.data.remote.dto.guardian

import kotlinx.serialization.Serializable

@Serializable
data class RegisterGuardianRequest(
    val name: String,
    val email: String,
    /** 보호자 이메일로 받은 6자리 인증 코드. */
    val code: String,
)
