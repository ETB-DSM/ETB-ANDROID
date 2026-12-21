package com.aicane.app.domain.repository

import com.aicane.app.domain.model.Guardian

interface GuardianRepository {
    suspend fun registerGuardian(name: String, email: String): Result<Guardian>
    suspend fun getGuardians(): Result<List<Guardian>>
    /** 이메일 수정. 빈 값은 허용하지 않는다. */
    suspend fun updateGuardianEmail(guardianId: String, email: String): Result<Guardian>
    suspend fun deleteGuardian(guardianId: String): Result<Unit>
}
