package com.aicane.app.data.remote.dto.guardian

import kotlinx.serialization.Serializable

@Serializable
data class SendGuardianCodeResponse(
    val message: String = "",
    /** 코드 유효 시간(초). */
    val expiresInSec: Int = 300,
    /** 같은 이메일로 다시 받기까지 기다려야 하는 시간(초). */
    val resendAfterSec: Int = 60,
)
