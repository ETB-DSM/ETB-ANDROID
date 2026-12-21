package com.aicane.app.data.remote.dto.guardian

import kotlinx.serialization.Serializable

/** PATCH 요청. 이메일만 수정한다(빈 값은 서버가 400으로 거부). 그 주소로 받은 인증 코드가 필요하다. */
@Serializable
data class UpdateGuardianRequest(
    val email: String,
    val code: String,
)
