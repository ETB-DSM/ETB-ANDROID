package com.aicane.app.data.remote.dto.guardian

import kotlinx.serialization.Serializable

@Serializable
data class GuardianResponse(
    val guardianId: String,
    val name: String,
    // phone은 서버에서 Deprecated(항상 ""). 받지 않는다.
    val email: String? = null,
    /** 인증 코드로 확인된 이메일인지. 서버는 인증된 보호자에게만 SOS 메일을 보낸다. */
    val emailVerified: Boolean = false,
)
