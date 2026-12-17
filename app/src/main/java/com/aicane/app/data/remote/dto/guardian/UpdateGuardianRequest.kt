package com.aicane.app.data.remote.dto.guardian

import kotlinx.serialization.Serializable

/** PATCH 요청. email은 기본값이 없어 ""(삭제)도 항상 전송된다. */
@Serializable
data class UpdateGuardianRequest(
    val email: String,
)
