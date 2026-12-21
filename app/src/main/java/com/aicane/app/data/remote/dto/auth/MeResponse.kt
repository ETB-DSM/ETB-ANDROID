package com.aicane.app.data.remote.dto.auth

import kotlinx.serialization.Serializable

@Serializable
data class MeResponse(
    val userId: String,
    val email: String,
    val nickname: String,
)
