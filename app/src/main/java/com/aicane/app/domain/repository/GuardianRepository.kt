package com.aicane.app.domain.repository

import com.aicane.app.domain.model.Guardian
import com.aicane.app.domain.model.GuardianCodeSent

/** 서버가 이유를 알려 준 실패는 [com.aicane.app.domain.model.GuardianException]으로 돌려준다. */
interface GuardianRepository {
    /** 보호자 이메일로 인증 코드를 보낸다. */
    suspend fun sendCode(email: String): Result<GuardianCodeSent>
    suspend fun registerGuardian(name: String, email: String, code: String): Result<Guardian>
    suspend fun getGuardians(): Result<List<Guardian>>
    /** 이메일 수정(같은 주소면 인증). 빈 값은 허용하지 않고, 그 주소로 받은 코드가 필요하다. */
    suspend fun updateGuardianEmail(guardianId: String, email: String, code: String): Result<Guardian>
    suspend fun deleteGuardian(guardianId: String): Result<Unit>
}
