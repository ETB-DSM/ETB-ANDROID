package com.aicane.app.data.remote.dto.guardian

import kotlinx.serialization.Serializable

/** PATCH 요청. 이메일만 수정한다(빈 값은 서버가 400으로 거부). */
@Serializable
data class UpdateGuardianRequest(
    val email: String,
)
