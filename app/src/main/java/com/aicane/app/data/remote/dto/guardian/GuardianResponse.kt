package com.aicane.app.data.remote.dto.guardian

import kotlinx.serialization.Serializable

@Serializable
data class GuardianResponse(
    val guardianId: String,
    val name: String,
    // phone은 서버에서 Deprecated(항상 ""). 받지 않는다.
    val email: String? = null,
)
