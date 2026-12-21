package com.aicane.app.data.remote.dto.guardian

import kotlinx.serialization.Serializable

/** 보호자 이메일로 인증 코드를 보내 달라는 요청. */
@Serializable
data class SendGuardianCodeRequest(
    val email: String,
)
